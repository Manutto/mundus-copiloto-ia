import argparse
import os
import threading
import psycopg
from dotenv import find_dotenv, load_dotenv
from pgvector.psycopg import register_vector
from sentence_transformers import SentenceTransformer

load_dotenv(find_dotenv())


def _req_env(nombre: str) -> str:
    valor = os.getenv(nombre)
    if not valor:
        raise RuntimeError(f"Falta la variable de entorno requerida: {nombre}")
    return valor


DB_HOST = os.getenv("DB_HOST", "127.0.0.1")
DB_NAME = _req_env("DB_NAME")
DB_USER = _req_env("DB_USER")
DB_PASSWORD = _req_env("DB_PASSWORD")
DB_PORT = _req_env("DB_PORT")
MODELO_NOMBRE = os.getenv("EMBEDDING_MODEL", "intfloat/multilingual-e5-base")

_modelo = None
_candado_modelo = threading.Lock()


def obtener_modelo() -> SentenceTransformer:
    """Carga e5 una sola vez aunque lleguen varias secciones en paralelo.

    RAG_DISPOSITIVO=cpu deja la GPU libre para el LLM local (vacío = automático)."""
    global _modelo
    with _candado_modelo:
        if _modelo is None:
            _modelo = SentenceTransformer(MODELO_NOMBRE, device=os.getenv("RAG_DISPOSITIVO") or None)
    return _modelo


def buscar_hibrido(
    consulta: str,
    top_k: int = 8,
    fuente_tipo: str | None = None,
    k_rrf: int = 60,
    candidatos: int = 40,
    tipologia: str | None = None,
    seccion_ddp: str | None = None,
) -> list[dict]:
    modelo = obtener_modelo()
    vector_consulta = modelo.encode(
        f"query: {consulta}", normalize_embeddings=True
    ).tolist()

    filtro_sql = """
        AND (%(fuente_tipo)s::text IS NULL OR fuente_tipo = %(fuente_tipo)s)
        AND (%(tipologia)s::text IS NULL OR tipologia = %(tipologia)s)
        AND (%(seccion_ddp)s::text IS NULL OR seccion_ddp = %(seccion_ddp)s
             OR %(seccion_ddp)s = ANY(secciones_ddp))
    """

    sql = f"""
    WITH vec AS (
        SELECT
            id,
            ROW_NUMBER() OVER (ORDER BY embedding <=> %(vec)s::vector) AS r_vec,
            1 - (embedding <=> %(vec)s::vector) AS sim_coseno
        FROM rag_fragmento
        WHERE length(texto) >= 120 {filtro_sql}
        ORDER BY embedding <=> %(vec)s::vector
        LIMIT %(candidatos)s
    ),
    lex AS (
        SELECT
            id,
            ROW_NUMBER() OVER (
                ORDER BY ts_rank_cd(tsv, websearch_to_tsquery('spanish', %(q)s)) DESC
            ) AS r_lex
        FROM rag_fragmento
        WHERE length(texto) >= 120
            AND tsv @@ websearch_to_tsquery('spanish', %(q)s)
            {filtro_sql}
        ORDER BY ts_rank_cd(tsv, websearch_to_tsquery('spanish', %(q)s)) DESC
        LIMIT %(candidatos)s
    ),
    fusion AS (
        SELECT
            COALESCE(vec.id, lex.id) AS id,
            COALESCE(1.0 / (%(k_rrf)s + vec.r_vec), 0.0)
            + COALESCE(1.0 / (%(k_rrf)s + lex.r_lex), 0.0) AS score_rrf,
            vec.sim_coseno,
            vec.r_vec,
            lex.r_lex
        FROM vec
        FULL OUTER JOIN lex ON vec.id = lex.id
    )
    SELECT
        f.id,
        f.fuente_tipo,
        f.documento_id,
        f.titulo,
        f.expediente_id,
        f.tipologia,
        f.seccion_ddp,
        f.secciones_ddp,
        f.seccion_ddp_origen,
        f.fuente_url,
        f.pagina,
        f.texto,
        fu.score_rrf,
        fu.sim_coseno,
        fu.r_vec,
        fu.r_lex
    FROM fusion fu
    JOIN rag_fragmento f ON f.id = fu.id
    ORDER BY fu.score_rrf DESC
    LIMIT %(top_k)s;
    """

    params = {
        "vec": vector_consulta,
        "q": consulta,
        "fuente_tipo": fuente_tipo,
        "tipologia": tipologia,
        "seccion_ddp": seccion_ddp,
        "candidatos": candidatos,
        "k_rrf": k_rrf,
        "top_k": top_k,
    }

    with psycopg.connect(
        dbname=DB_NAME, user=DB_USER, password=DB_PASSWORD, host=DB_HOST, port=DB_PORT
    ) as conn:
        register_vector(conn)
        with conn.cursor() as cur:
            cur.execute(sql, params)
            columnas = [desc.name for desc in cur.description]
            return [dict(zip(columnas, fila)) for fila in cur.fetchall()]


def main():
    parser = argparse.ArgumentParser(description="Prueba búsqueda híbrida RAG.")
    parser.add_argument("consulta", help="Texto de búsqueda")
    parser.add_argument("--top-k", type=int, default=5)
    parser.add_argument("--fuente", default=None, help="Filtrar por fuente_tipo (ej. GUIA, CRITERIO, PAS)")
    parser.add_argument("--tipologia")
    parser.add_argument("--seccion-ddp")
    args = parser.parse_args()

    resultados = buscar_hibrido(args.consulta, top_k=args.top_k, fuente_tipo=args.fuente,
                               tipologia=args.tipologia, seccion_ddp=args.seccion_ddp)
    print(f"\nResultados para: '{args.consulta}' (total: {len(resultados)})\n")
    for i, r in enumerate(resultados, 1):
        sim = f"{r['sim_coseno']:.3f}" if r["sim_coseno"] is not None else "N/A"
        print(f"[{i}] ({r['fuente_tipo']}) {r['titulo']} | p.{r['pagina']}")
        print(f"    RRF={r['score_rrf']:.4f} | sim={sim} | r_vec={r['r_vec']} | r_lex={r['r_lex']}")
        print(f"    {r['texto'][:220].replace(chr(10), ' ')}...\n")


if __name__ == "__main__":
    main()

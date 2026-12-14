import argparse
import hashlib
import json
import os
import psycopg
from dotenv import find_dotenv, load_dotenv
from pgvector.psycopg import register_vector
from sentence_transformers import SentenceTransformer

load_dotenv(find_dotenv())

MODELO_NOMBRE = os.getenv("EMBEDDING_MODEL", "intfloat/multilingual-e5-base")
RUTA_DEFECTO = "output/ingesta/2026-10-20-final/fragmentos.jsonl"
FUENTES_INDEXABLES = {"GUIA", "CRITERIO", "PAS", "DDP"}


def _req_env(nombre: str) -> str:
    valor = os.getenv(nombre)
    if not valor:
        raise RuntimeError(f"Falta la variable de entorno requerida: {nombre}")
    return valor


def parsear_registro(datos: dict) -> dict | None:
    texto = datos.get("texto") or ""
    if len(texto.strip()) < 80:
        return None

    fuente = datos.get("fuente") or {}
    metadatos = datos.get("metadatos") or {}

    sha256_texto = datos.get("sha256_texto") or hashlib.sha256(texto.encode("utf-8")).hexdigest()
    frag_id = datos.get("id") or sha256_texto

    doc_id = fuente.get("id")
    try:
        doc_id = int(doc_id) if doc_id is not None else None
    except (ValueError, TypeError):
        doc_id = None

    pagina = metadatos.get("pagina_pdf")
    try:
        pagina = int(pagina) if pagina is not None else None
    except (ValueError, TypeError):
        pagina = None

    seccion = datos.get("seccion_ddp") or metadatos.get("seccion_ddp")
    variantes = metadatos.get("secciones_ddp")
    secciones = dict.fromkeys(
        codigo for codigo in [seccion, *(variantes if isinstance(variantes, list) else [])]
        if isinstance(codigo, str) and codigo
    )
    return {
        "id": str(frag_id),
        "fuente_tipo": str(fuente.get("tipo") or "DESCONOCIDO"),
        "documento_id": doc_id,
        "expediente_id": datos.get("expediente_id") or fuente.get("expediente_id") or metadatos.get("expediente_id"),
        "titulo": fuente.get("nombre") or fuente.get("titulo"),
        "tipologia": datos.get("tipologia") or fuente.get("tipologia") or metadatos.get("tipologia"),
        "seccion_ddp": seccion,
        "secciones_ddp": list(secciones),
        "seccion_ddp_origen": metadatos.get("seccion_ddp_origen"),
        "fuente_url": fuente.get("url_final") or fuente.get("url"),
        "pagina": pagina,
        "texto": texto,
        "sha256_texto": sha256_texto,
    }


def insertar_lote(cursor, modelo: SentenceTransformer, lote: list[dict]) -> int:
    if not lote:
        return 0
    lote = list({item["id"]: item for item in lote}.values())
    cursor.execute(
        "SELECT id, sha256_texto, modelo_embedding FROM rag_fragmento WHERE id = ANY(%s)",
        ([item["id"] for item in lote],),
    )
    existentes = {fid: (sha, nombre) for fid, sha, nombre in cursor.fetchall()}
    pendientes = []
    sin_cambio = []
    for item in lote:
        if existentes.get(item["id"]) == (item["sha256_texto"], MODELO_NOMBRE):
            sin_cambio.append(item)
        else:
            pendientes.append(item)

    if sin_cambio:
        cursor.executemany(
            """
            UPDATE rag_fragmento SET
                fuente_tipo = %(fuente_tipo)s, documento_id = %(documento_id)s,
                expediente_id = %(expediente_id)s, titulo = %(titulo)s,
                tipologia = %(tipologia)s, seccion_ddp = %(seccion_ddp)s,
                secciones_ddp = %(secciones_ddp)s, seccion_ddp_origen = %(seccion_ddp_origen)s,
                fuente_url = %(fuente_url)s, pagina = %(pagina)s
            WHERE id = %(id)s AND ROW(fuente_tipo, documento_id, expediente_id, titulo,
                tipologia, seccion_ddp, secciones_ddp, seccion_ddp_origen, fuente_url, pagina)
                IS DISTINCT FROM ROW(%(fuente_tipo)s::text, %(documento_id)s::bigint,
                    %(expediente_id)s::text, %(titulo)s::text, %(tipologia)s::text,
                    %(seccion_ddp)s::text, %(secciones_ddp)s::text[], %(seccion_ddp_origen)s::text,
                    %(fuente_url)s::text, %(pagina)s::int)
            """,
            sin_cambio,
        )
    if not pendientes:
        return 0

    textos_e5 = [f"passage: {item['texto']}" for item in pendientes]
    vectores = modelo.encode(
        textos_e5,
        batch_size=len(pendientes),
        normalize_embeddings=True,
        show_progress_bar=False,
    )

    filas = [
        (
            item["id"],
            item["fuente_tipo"],
            item["documento_id"],
            item["expediente_id"],
            item["titulo"],
            item["tipologia"],
            item["seccion_ddp"],
            item["secciones_ddp"],
            item["seccion_ddp_origen"],
            item["fuente_url"],
            item["pagina"],
            item["texto"],
            item["sha256_texto"],
            MODELO_NOMBRE,
            vec.tolist(),
        )
        for item, vec in zip(pendientes, vectores, strict=True)
    ]

    cursor.executemany(
        """
        INSERT INTO rag_fragmento (
            id, fuente_tipo, documento_id, expediente_id, titulo,
            tipologia, seccion_ddp, secciones_ddp, seccion_ddp_origen, fuente_url,
            pagina, texto, sha256_texto,
            modelo_embedding, embedding
        )
        VALUES (%s, %s, %s, %s, %s, %s, %s, %s, %s, %s, %s, %s, %s, %s, %s)
        ON CONFLICT (id) DO UPDATE SET
            fuente_tipo = EXCLUDED.fuente_tipo,
            documento_id = EXCLUDED.documento_id,
            expediente_id = EXCLUDED.expediente_id,
            titulo = EXCLUDED.titulo,
            tipologia = EXCLUDED.tipologia,
            seccion_ddp = EXCLUDED.seccion_ddp,
            secciones_ddp = EXCLUDED.secciones_ddp,
            seccion_ddp_origen = EXCLUDED.seccion_ddp_origen,
            fuente_url = EXCLUDED.fuente_url,
            pagina = EXCLUDED.pagina,
            texto = EXCLUDED.texto,
            sha256_texto = EXCLUDED.sha256_texto,
            modelo_embedding = EXCLUDED.modelo_embedding,
            embedding = EXCLUDED.embedding,
            indexado_en = now()
        """,
        filas,
    )
    return len(filas)


def main():
    parser = argparse.ArgumentParser(description="Indexa fragmentos SEIA en rag_fragmento.")
    parser.add_argument("--archivo", default=os.getenv("RUTA_JSONL", RUTA_DEFECTO))
    parser.add_argument("--limite", type=int, default=None, help="Máximo de fragmentos a indexar")
    parser.add_argument("--lote", type=int, default=64, help="Tamaño de lote para embeddings")
    args = parser.parse_args()

    if args.lote < 1 or (args.limite is not None and args.limite < 0):
        parser.error("--lote debe ser positivo y --limite no negativo")

    conexion = {
        "dbname": _req_env("DB_NAME"),
        "user": _req_env("DB_USER"),
        "password": _req_env("DB_PASSWORD"),
        "host": os.getenv("DB_HOST", "127.0.0.1"),
        "port": _req_env("DB_PORT"),
    }
    print(f"Cargando modelo {MODELO_NOMBRE}...")
    modelo = SentenceTransformer(MODELO_NOMBRE)
    conn = psycopg.connect(**conexion)
    register_vector(conn)

    total_procesados = 0
    total_vectorizados = 0
    lote = []

    with conn.cursor() as cursor, open(args.archivo, "r", encoding="utf-8") as f:
        for linea in f:
            if args.limite is not None and total_procesados + len(lote) >= args.limite:
                break

            linea = linea.strip()
            if not linea:
                continue

            registro = parsear_registro(json.loads(linea))
            if not registro or registro["fuente_tipo"] not in FUENTES_INDEXABLES:
                continue

            lote.append(registro)

            if len(lote) >= args.lote:
                total_vectorizados += insertar_lote(cursor, modelo, lote)
                total_procesados += len(lote)
                conn.commit()
                print(f"Procesados: {total_procesados}; vectorizados: {total_vectorizados}")
                lote.clear()

        if lote:
            total_vectorizados += insertar_lote(cursor, modelo, lote)
            total_procesados += len(lote)
            conn.commit()
            print(f"Procesados: {total_procesados}; vectorizados: {total_vectorizados}")

    conn.close()
    print(f"Listo. Procesados: {total_procesados}; vectorizados: {total_vectorizados}")


if __name__ == "__main__":
    main()

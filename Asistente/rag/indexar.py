import argparse
import hashlib
import json
import os
import psycopg
from dotenv import load_dotenv
from pgvector.psycopg import register_vector
from sentence_transformers import SentenceTransformer

load_dotenv(dotenv_path="../.env")

DB_HOST = os.getenv("DB_HOST", "localhost")
DB_NAME = os.getenv("DB_NAME", "mundus")
DB_USER = os.getenv("DB_USER", "postgres")
DB_PASS = os.getenv("DB_PASSWORD") or os.getenv("DB_PASS", "postgres")
DB_PORT = os.getenv("DB_PORT", "5432")

MODELO_NOMBRE = "intfloat/multilingual-e5-base"
RUTA_DEFECTO = "output/ingesta/2026-10-20-final/fragmentos.jsonl"


def parsear_registro(datos: dict) -> dict | None:
    texto = (datos.get("texto") or "").strip()
    if not texto:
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
    textos_e5 = [f"passage: {item['texto']}" for item in lote]
    vectores = modelo.encode(
        textos_e5,
        batch_size=len(lote),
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
        for item, vec in zip(lote, vectores)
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
            embedding = EXCLUDED.embedding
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

    print(f"Cargando modelo {MODELO_NOMBRE}...")
    modelo = SentenceTransformer(MODELO_NOMBRE)

    conn = psycopg.connect(
        dbname=DB_NAME, user=DB_USER, password=DB_PASS, host=DB_HOST, port=DB_PORT
    )
    register_vector(conn)

    total_procesados = 0
    lote = []

    with conn.cursor() as cursor, open(args.archivo, "r", encoding="utf-8") as f:
        for linea in f:
            if args.limite is not None and total_procesados + len(lote) >= args.limite:
                break

            linea = linea.strip()
            if not linea:
                continue

            registro = parsear_registro(json.loads(linea))
            if not registro:
                continue

            lote.append(registro)

            if len(lote) >= args.lote:
                total_procesados += insertar_lote(cursor, modelo, lote)
                conn.commit()
                print(f"Indexados: {total_procesados}")
                lote.clear()

        if lote:
            total_procesados += insertar_lote(cursor, modelo, lote)
            conn.commit()
            print(f"Indexados: {total_procesados}")

    conn.close()
    print(f"Listo. Total procesados: {total_procesados}")


if __name__ == "__main__":
    main()

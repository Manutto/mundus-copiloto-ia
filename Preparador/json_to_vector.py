import os
import json
import hashlib
import psycopg2
from sentence_transformers import SentenceTransformer
from pgvector.psycopg2 import register_vector
from dotenv import load_dotenv

load_dotenv(dotenv_path="../.env")

DB_HOST = os.getenv("DB_HOST", "localhost")
DB_NAME = os.getenv("DB_NAME", "mundus")      
DB_USER = os.getenv("DB_USER", "postgres")    
DB_PASS = os.getenv("DB_PASS", "postgres")    
DB_PORT = os.getenv("DB_PORT", "5432")

RUTA_JSONL = os.getenv("RUTA_JSONL", "output/curacion/2026-10-20-final/permisos_revisados.jsonl")

def obtener_hash(texto):
    return hashlib.sha256(texto.encode('utf-8')).hexdigest()

def principal():
    conn = psycopg2.connect(dbname=DB_NAME, user=DB_USER, password=DB_PASS, host=DB_HOST, port=DB_PORT)
    register_vector(conn)
    cursor = conn.cursor()

    modelo = SentenceTransformer('intfloat/multilingual-e5-base')

    frag_count = 0
    doc_count = 0

    with open(RUTA_JSONL, 'r', encoding='utf-8') as f:
        for linea in f:
            datos = json.loads(linea)
            
            texto_fragmento = datos.get('texto', datos.get('contenido', datos.get('fragmento', '')))
            
            if not texto_fragmento:
                evidencias = datos.get('evidencias', [])
                if evidencias and isinstance(evidencias, list):
                    for ev in evidencias:
                        if isinstance(ev, dict):
                            texto_fragmento = ev.get('texto', '')
                            if texto_fragmento:
                                break
            
            if not texto_fragmento:
                continue
                
            tipo_doc = str(datos.get('tipo', 'DOC'))[:12] 
            
            id_bruto = datos.get('id', 1)
            try:
                id_doc = int(id_bruto)
            except (ValueError, TypeError):
                id_doc = abs(hash(str(id_bruto))) % 1000000

            titulo = datos.get('titulo', datos.get('nombre', 'Documento sin titulo'))
            
            hash_registro = obtener_hash(titulo)
            hash_pdf = obtener_hash(titulo + "_pdf")

            cursor.execute("""
                INSERT INTO sea_documento (tipo_documento, id_documento, nombre, datos_json, sha256_registro) 
                VALUES (%s, %s, %s, %s, %s) 
                ON CONFLICT (tipo_documento, id_documento) DO NOTHING
            """, (tipo_doc, id_doc, titulo, json.dumps(datos), hash_registro))
            doc_count += 1
            
            cursor.execute("""
                INSERT INTO sea_pdf_version (tipo_documento, id_documento, url_pdf, sha256_pdf, pdf_original, bytes_pdf, numero_paginas, paginas_sin_texto, caracteres, datos_json) 
                VALUES (%s, %s, %s, %s, %s, %s, %s, %s, %s, %s) 
                ON CONFLICT (tipo_documento, id_documento, sha256_pdf) DO NOTHING
            """, (tipo_doc, id_doc, 'ingesta_json_local', hash_pdf, b'\x00', 0, datos.get('paginas_totales', 1), 0, len(texto_fragmento), json.dumps(datos)))
            
            cursor.execute("SELECT id FROM sea_pdf_version WHERE tipo_documento = %s AND id_documento = %s AND sha256_pdf = %s", (tipo_doc, id_doc, hash_pdf))
            version_id = cursor.fetchone()[0]

            frag_count += 1
            pagina = datos.get('pagina', 1)
            texto_hash = obtener_hash(texto_fragmento)
            
            cursor.execute("""
                INSERT INTO sea_fragmento 
                (version_id, orden, pagina_inicio, pagina_fin, offset_inicio, offset_fin, texto, sha256_texto, algoritmo) 
                VALUES (%s, %s, %s, %s, %s, %s, %s, %s, %s)
                ON CONFLICT (version_id, orden) DO NOTHING
            """, (version_id, frag_count, pagina, pagina, 0, len(texto_fragmento), texto_fragmento, texto_hash, 'procesamiento_json'))
            
            vector = modelo.encode(texto_fragmento).tolist()
            cursor.execute("""
                INSERT INTO fragmento_embedding (sea_fragmento_version_id, sea_fragmento_orden, embedding) 
                VALUES (%s, %s, %s)
            """, (version_id, frag_count, vector))

    conn.commit()
    cursor.close()
    conn.close()

if __name__ == "__main__":
    principal()
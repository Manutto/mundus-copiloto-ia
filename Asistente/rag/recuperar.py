
import os
import re
import unicodedata

from rag import buscar

FUENTES_GUIA = ("GUIA", "CRITERIO", "PAS")
FUENTES = (*FUENTES_GUIA, "DDP")


def _umbral() -> float:
    valor = float(os.getenv("RAG_UMBRAL", "0.70"))
    if not 0 <= valor <= 1:
        raise ValueError("RAG_UMBRAL debe estar entre 0 y 1")
    return valor


def _tiene_secciones_secundarias(cur) -> bool:
    cur.execute("""
        SELECT EXISTS (
            SELECT 1 FROM pg_attribute
            WHERE attrelid = 'rag_fragmento'::regclass
              AND attname = 'secciones_ddp' AND NOT attisdropped
        )
    """)
    return cur.fetchone()[0]


def _buscar_grupo(cur, *, consulta, vector, fuentes, limite, umbral,
                  tipologia=None, seccion=None, excluir_proyecto=None, tecnologia=None):
    if not fuentes or limite == 0:
        return []
    filtro = "fuente_tipo = ANY(%(fuentes)s::text[]) AND length(texto) >= 80"
    if tipologia is not None:
        filtro += " AND rtrim(lower(tipologia), '.') = %(tipologia)s"
    titulo_normalizado = (
        "regexp_replace(translate(lower(coalesce(titulo, '')), 'áéíóúüñ', 'aeiouun'), "
        "'[^a-z0-9]+', '', 'g')"
    )
    if excluir_proyecto:
        filtro += f" AND strpos({titulo_normalizado}, %(excluir_proyecto)s) = 0"
    if tecnologia:
        filtro += f" AND strpos({titulo_normalizado}, %(tecnologia)s) > 0"
    if seccion is not None:
        filtro_seccion = "seccion_ddp = %(seccion)s"
        if _tiene_secciones_secundarias(cur):
            filtro_seccion += " OR %(seccion)s = ANY(secciones_ddp)"
        filtro += f" AND ({filtro_seccion})"

    sql = f"""
    WITH vec_candidatos AS (
        SELECT id, embedding <=> %(vec)s::vector AS distancia
        FROM rag_fragmento
        WHERE {filtro}
          AND 1 - (embedding <=> %(vec)s::vector) >= %(umbral)s
        ORDER BY embedding <=> %(vec)s::vector
        LIMIT %(candidatos)s
    ), vec AS (
        SELECT id, ROW_NUMBER() OVER (ORDER BY distancia, id) AS rango
        FROM vec_candidatos
    ), lex_candidatos AS (
        SELECT id, ts_rank_cd(tsv, websearch_to_tsquery('spanish', %(q)s)) AS rango_lex
        FROM rag_fragmento
        WHERE {filtro}
          AND tsv @@ websearch_to_tsquery('spanish', %(q)s)
          AND 1 - (embedding <=> %(vec)s::vector) >= %(umbral)s
        ORDER BY rango_lex DESC, id
        LIMIT %(candidatos)s
    ), lex AS (
        SELECT id, ROW_NUMBER() OVER (ORDER BY rango_lex DESC, id) AS rango
        FROM lex_candidatos
    ), fusion AS (
        SELECT COALESCE(vec.id, lex.id) AS id,
               COALESCE(1.0 / (60 + vec.rango), 0.0)
               + COALESCE(1.0 / (60 + lex.rango), 0.0) AS score_rrf
        FROM vec FULL OUTER JOIN lex ON vec.id = lex.id
    )
    SELECT f.id AS "fragmentoId", f.fuente_tipo AS "fuenteTipo",
           f.documento_id AS "documentoId", f.expediente_id AS "expedienteId",
           f.titulo,
           CASE WHEN f.fuente_tipo = 'DDP' AND %(seccion)s::text IS NOT NULL
                THEN %(seccion)s::text ELSE f.seccion_ddp END AS "seccionDdp",
           f.pagina, f.texto,
           1 - (f.embedding <=> %(vec)s::vector) AS similitud
    FROM fusion JOIN rag_fragmento f ON f.id = fusion.id
    ORDER BY fusion.score_rrf DESC, similitud DESC, f.id
    LIMIT %(limite)s
    """
    cur.execute(sql, {"vec": vector, "q": consulta, "fuentes": list(fuentes),
                      "limite": limite, "umbral": umbral, "candidatos": max(40, limite),
                      "tipologia": tipologia, "seccion": seccion,
                      "excluir_proyecto": excluir_proyecto, "tecnologia": tecnologia})
    columnas = [d.name for d in cur.description]
    return [dict(zip(columnas, fila)) for fila in cur.fetchall()]


def buscar_filtrado(consulta: str, *, tipologia: str | None = None,
                    seccion_ddp: str | None = None, fuentes: list[str] | None = None,
                    k_guia: int = 4, k_ddp: int = 4, excluir_proyecto: str | None = None,
                    tecnologia: str | None = None) -> list[dict]:
    consulta = consulta.strip()
    if not consulta:
        raise ValueError("consulta no puede estar vacia")
    if not all(isinstance(k, int) and 0 <= k <= 20 for k in (k_guia, k_ddp)):
        raise ValueError("k_guia y k_ddp deben estar entre 0 y 20")
    seleccion = set(FUENTES if fuentes is None else fuentes)
    if seleccion - set(FUENTES):
        raise ValueError("Fuente no admitida por B07")
    umbral = _umbral()
    guias = [f for f in FUENTES_GUIA if f in seleccion]
    ddp = ["DDP"] if "DDP" in seleccion else []
    if not ((guias and k_guia) or (ddp and k_ddp)):
        return []
    if tipologia is not None:
        tipologia = tipologia.strip().lower().rstrip(".") or None
    if seccion_ddp is not None:
        seccion_ddp = seccion_ddp.strip() or None
    vector = buscar.obtener_modelo().encode(
        f"query: {consulta}", normalize_embeddings=True
    ).tolist()
    with buscar.psycopg.connect(dbname=buscar.DB_NAME, user=buscar.DB_USER,
                                 password=buscar.DB_PASSWORD, host=buscar.DB_HOST,
                                 port=buscar.DB_PORT) as conn:
        buscar.register_vector(conn)
        with conn.cursor() as cur:
            comunes = dict(consulta=consulta, vector=vector, umbral=umbral)
            nacionales = _buscar_grupo(cur, **comunes, fuentes=guias, limite=k_guia)
            proyectos = _buscar_grupo(cur, **comunes, fuentes=ddp, limite=k_ddp, tipologia=tipologia,
                                      seccion=seccion_ddp, excluir_proyecto=excluir_proyecto, tecnologia=tecnologia)
    return nacionales + proyectos


def _nombre_normalizado(texto: str) -> str:
    simple = unicodedata.normalize("NFD", texto.lower())
    return re.sub(r"[^a-z0-9]", "", simple)


def buscar_comparables(consulta: str, *, seccion: str, tipologia: str,
                       descripcion_tipologia: str, nombre_proyecto: str) -> list[dict]:
    if not tipologia.strip().rstrip("."):
        return []
    familia = _nombre_normalizado(descripcion_tipologia + " " + nombre_proyecto)
    tecnologias = ("hidroelectric", "fotovoltaic", "eolic", "termoelectric", "geotermic")
    tecnologia = next((opcion for opcion in tecnologias if opcion in familia), None)
    return buscar_filtrado(
        consulta, tipologia=tipologia, seccion_ddp=seccion, fuentes=["DDP"], k_guia=0, k_ddp=2,
        excluir_proyecto=_nombre_normalizado(nombre_proyecto), tecnologia=tecnologia,
    )


def texto_referencial(texto: str) -> str:
    fragmentos = re.split(r"(?<=[.!?])\s+|\n+", texto[:1400])
    return " ".join(p.strip() for p in fragmentos if not re.search(r"\d", p) and len(p.strip()) >= 35)

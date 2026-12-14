"""Prueba de recuperación del RAG con el set dorado (DAS, sección 5.2).

Indexa el mini-corpus `eval/rag/corpus_prueba.jsonl` con el código de I3 (`rag.indexar`) en una
base PostgreSQL + pgvector desechable, consulta cada pregunta de `eval/rag/set_dorado.jsonl` con
`rag.buscar.buscar_hibrido` (e5 real) y exige recall@5 >= 0,80 y MRR@5 >= 0,60.

Necesita las variables DB_HOST, DB_PORT, DB_NAME, DB_USER y DB_PASSWORD, y RAG_BD_DESECHABLE=1:
la prueba BORRA la tabla rag_fragmento antes de indexar. En el CI (variable CI) falla si falta
RAG_BD_DESECHABLE; en local se omite, para no borrar una base de desarrollo por error.
"""

import json
import os
from pathlib import Path

import pytest

RAIZ = Path(__file__).resolve().parents[2]
CORPUS = RAIZ / "eval" / "rag" / "corpus_prueba.jsonl"
SET_DORADO = RAIZ / "eval" / "rag" / "set_dorado.jsonl"
ESQUEMA = RAIZ / "Backend" / "src" / "main" / "resources" / "schema.sql"
RESULTADO = RAIZ / "eval" / "resultados" / "recuperacion.json"

TOP_K = 5
# Umbrales iniciales del DAS (5.2). Se ajustan una vez con el primer baseline y desde ahí solo suben.
UMBRAL_RECALL = 0.80
UMBRAL_MRR = 0.60


def leer_jsonl(ruta: Path) -> list[dict]:
    with ruta.open(encoding="utf-8") as archivo:
        return [json.loads(linea) for linea in archivo if linea.strip()]


def metricas(esperados: list[str], obtenidos: list[str]) -> tuple[float, float]:
    """recall@k y rango recíproco del primer acierto dentro de los k resultados."""
    relevantes = set(esperados)
    recall = len(relevantes & set(obtenidos)) / len(relevantes)
    rr = next((1 / pos for pos, fid in enumerate(obtenidos, 1) if fid in relevantes), 0.0)
    return recall, rr


def test_metricas_calcula_recall_y_rango_reciproco():
    assert metricas(["a"], ["x", "a", "y"]) == (1.0, 0.5)
    assert metricas(["a", "b"], ["b", "x"]) == (0.5, 1.0)
    assert metricas(["a"], ["x", "y"]) == (0.0, 0.0)


def test_set_dorado_apunta_a_fragmentos_del_mini_corpus():
    corpus = {f["id"] for f in leer_jsonl(CORPUS)}
    consultas = leer_jsonl(SET_DORADO)
    assert len(consultas) >= 15, "el DAS pide al menos 15 consultas"
    for c in consultas:
        assert c["consulta"].strip(), c["id"]
        assert c["esperados"], c["id"]
        faltan = set(c["esperados"]) - corpus
        assert not faltan, f"{c['id']}: fragmentos que no están en el mini-corpus: {faltan}"


def test_recupera_ddp_por_codigo_c1_secundario(base_indexada):
    import psycopg
    from pgvector.psycopg import register_vector

    from rag import indexar

    buscar = base_indexada
    registro = {
        "id": "ddp-prueba-c1",
        "texto": (
            "La fase de construcción contempla áreas para el almacenamiento temporal "
            "de residuos sólidos, residuos líquidos y productos químicos. "
            "Los planos de las instalaciones de faena identifican estas áreas."
        ),
        "fuente": {"tipo": "DDP", "titulo": "Descripción de proyecto",
                   "url": "https://seia.sea.gob.cl/archivos/prueba.pdf"},
        "metadatos": {
            "tipologia": "c.", "expediente_id": "123", "pagina_pdf": 17,
            "seccion_ddp": "1.7.8", "secciones_ddp": ["1.7.8", "1.7.9", "1.7.10"],
            "seccion_ddp_origen": "3.6.8",
        },
    }
    with psycopg.connect(host=buscar.DB_HOST, port=buscar.DB_PORT, dbname=buscar.DB_NAME,
                         user=buscar.DB_USER, password=buscar.DB_PASSWORD, autocommit=True) as db:
        register_vector(db)
        try:
            with db.cursor() as cursor:
                incompleto = indexar.parsear_registro({
                    **registro, "fuente": {"tipo": "DDP"}, "metadatos": {},
                })
                modelo = buscar.obtener_modelo()
                assert indexar.insertar_lote(cursor, modelo, [incompleto]) == 1
                assert indexar.insertar_lote(cursor, modelo, [indexar.parsear_registro(registro)]) == 0
            resultados = buscar.buscar_hibrido("manejo de residuos líquidos", fuente_tipo="DDP",
                                               tipologia="c.", seccion_ddp="1.7.9")
            assert [r["id"] for r in resultados] == [registro["id"]]
            resultado = resultados[0]
            assert resultado["expediente_id"] == "123"
            assert resultado["titulo"] == "Descripción de proyecto"
            assert resultado["pagina"] == 17
            assert resultado["seccion_ddp_origen"] == "3.6.8"
            assert resultado["fuente_url"] == registro["fuente"]["url"]
            assert buscar.buscar_hibrido("residuos líquidos", fuente_tipo="DDP",
                                         tipologia="b.1", seccion_ddp="1.7.9") == []
        finally:
            db.execute("DELETE FROM rag_fragmento WHERE id = %s", (registro["id"],))


@pytest.fixture(scope="module")
def base_indexada():
    if os.getenv("RAG_BD_DESECHABLE") != "1":
        mensaje = "RAG_BD_DESECHABLE=1 es obligatorio: la prueba borra rag_fragmento"
        if os.getenv("CI"):
            pytest.fail(mensaje)
        pytest.skip(mensaje)
    import psycopg
    from pgvector.psycopg import register_vector

    from rag import buscar, indexar

    conexion = psycopg.connect(
        host=os.environ["DB_HOST"],
        port=os.environ["DB_PORT"],
        dbname=os.environ["DB_NAME"],
        user=os.environ["DB_USER"],
        password=os.environ["DB_PASSWORD"],
        autocommit=True,
    )
    with conexion:
        conexion.execute(ESQUEMA.read_text(encoding="utf-8"))
        register_vector(conexion)
        conexion.execute("DELETE FROM rag_fragmento")
        registros = [r for r in map(indexar.parsear_registro, leer_jsonl(CORPUS)) if r]
        with conexion.cursor() as cursor:
            indexar.insertar_lote(cursor, buscar.obtener_modelo(), registros)
        total = conexion.execute("SELECT count(*) FROM rag_fragmento").fetchone()[0]
    assert total == len(registros)
    return buscar


def test_recuperacion_cumple_los_umbrales_del_das(base_indexada):
    buscar = base_indexada
    detalle = []
    for c in leer_jsonl(SET_DORADO):
        obtenidos = [r["id"] for r in buscar.buscar_hibrido(c["consulta"], top_k=TOP_K)]
        recall, rr = metricas(c["esperados"], obtenidos)
        detalle.append({"id": c["id"], "recall": recall, "rr": rr, "obtenidos": obtenidos})
    recall_medio = sum(d["recall"] for d in detalle) / len(detalle)
    mrr = sum(d["rr"] for d in detalle) / len(detalle)

    RESULTADO.parent.mkdir(parents=True, exist_ok=True)
    RESULTADO.write_text(
        json.dumps(
            {
                "top_k": TOP_K,
                "recall_at_5": round(recall_medio, 4),
                "mrr_at_5": round(mrr, 4),
                "umbrales": {"recall_at_5": UMBRAL_RECALL, "mrr_at_5": UMBRAL_MRR},
                "consultas": detalle,
            },
            ensure_ascii=False,
            indent=2,
        ),
        encoding="utf-8",
    )
    print(f"recall@{TOP_K} = {recall_medio:.3f} · MRR@{TOP_K} = {mrr:.3f}")
    fallidas = [d["id"] for d in detalle if d["recall"] < 1]
    assert recall_medio >= UMBRAL_RECALL, f"recall@5 {recall_medio:.3f} < {UMBRAL_RECALL}; fallan {fallidas}"
    assert mrr >= UMBRAL_MRR, f"MRR@5 {mrr:.3f} < {UMBRAL_MRR}"

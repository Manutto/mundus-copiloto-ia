import secrets

import os
from unittest.mock import MagicMock, Mock

import pytest


@pytest.fixture
def recuperar(monkeypatch):
    for nombre, valor in {"DB_NAME": "mundus_test", "DB_USER": "postgres",
                          "DB_PASSWORD": secrets.token_hex(16), "DB_PORT": "5434"}.items():
        if not os.getenv(nombre):
            monkeypatch.setenv(nombre, valor)
    from rag import recuperar
    return recuperar


def test_grupos_independientes_y_un_embedding(recuperar, monkeypatch):
    modelo = Mock()
    modelo.encode.return_value.tolist.return_value = [1.0] * 768
    monkeypatch.setattr(recuperar.buscar, "obtener_modelo", lambda: modelo)
    monkeypatch.setattr(recuperar.buscar.psycopg, "connect", MagicMock())
    monkeypatch.setattr(recuperar.buscar, "register_vector", Mock())
    grupos = Mock(side_effect=[[{"fragmentoId": "g"}], [{"fragmentoId": "d"}]])
    monkeypatch.setattr(recuperar, "_buscar_grupo", grupos)
    monkeypatch.setenv("RAG_UMBRAL", "0.75")
    salida = recuperar.buscar_filtrado("vida util", tipologia="b.", seccion_ddp="1.3.6",
                                       fuentes=["GUIA", "DDP"], k_guia=2, k_ddp=3)
    assert salida == [{"fragmentoId": "g"}, {"fragmentoId": "d"}]
    modelo.encode.assert_called_once_with("query: vida util", normalize_embeddings=True)
    guia, ddp = [c.kwargs for c in grupos.call_args_list]
    assert guia["fuentes"] == ["GUIA"] and guia["limite"] == 2
    assert "tipologia" not in guia and "seccion" not in guia
    assert ddp["fuentes"] == ["DDP"] and ddp["limite"] == 3
    assert ddp["tipologia"] == "b" and ddp["seccion"] == "1.3.6"
    assert guia["umbral"] == ddp["umbral"] == 0.75


def test_validaciones_y_lista_vacia(recuperar, monkeypatch):
    modelo = Mock()
    monkeypatch.setattr(recuperar.buscar, "obtener_modelo", modelo)
    monkeypatch.setenv("RAG_UMBRAL", "0.70")
    assert recuperar.buscar_filtrado("vida util", fuentes=[]) == []
    assert recuperar.buscar_filtrado("vida util", k_guia=0, k_ddp=0) == []
    with pytest.raises(ValueError):
        recuperar.buscar_filtrado("vida util", fuentes=["RCA"])
    with pytest.raises(ValueError):
        recuperar.buscar_filtrado("vida util", k_ddp=-1)
    monkeypatch.setenv("RAG_UMBRAL", "nan")
    with pytest.raises(ValueError):
        recuperar.buscar_filtrado("vida util")
    modelo.assert_not_called()


def test_sql_filtros_c3_y_umbral(recuperar):
    if os.getenv("RAG_BD_DESECHABLE") != "1":
        if os.getenv("CI"):
            pytest.fail("RAG_BD_DESECHABLE=1 requerido")
        pytest.skip("Se requiere base desechable")
    import psycopg
    from pgvector.psycopg import register_vector

    vector = [1.0] + [0.0] * 767
    opuesto = [0.0, 1.0] + [0.0] * 766
    texto = "vida util del proyecto y fase de cierre. " * 4
    with psycopg.connect(host=os.environ["DB_HOST"], port=os.environ["DB_PORT"],
                         dbname=os.environ["DB_NAME"], user=os.environ["DB_USER"],
                         password=os.environ["DB_PASSWORD"]) as conn:
        conn.execute("CREATE EXTENSION IF NOT EXISTS vector")
        register_vector(conn)
        with conn.cursor() as cur:
            cur.execute("""CREATE TEMP TABLE rag_fragmento (
                id text PRIMARY KEY, fuente_tipo text, documento_id bigint,
                expediente_id text, titulo text, tipologia text, seccion_ddp text,
                pagina int, texto text, embedding vector(768),
                tsv tsvector GENERATED ALWAYS AS (to_tsvector('spanish', texto)) STORED
            ) ON COMMIT DROP""")
            for fid, fuente, tipologia, seccion, vec in [
                ("g", "GUIA", None, None, vector),
                ("d", "DDP", "b.", "1.3.6", vector),
                ("otra-tipologia", "DDP", "b.1", "1.3.6", vector),
                ("otra-seccion", "DDP", "b", "1.3.9", vector),
                ("baja-similitud", "DDP", "b", "1.3.6", opuesto),
            ]:
                cur.execute("INSERT INTO rag_fragmento (id, fuente_tipo, documento_id, expediente_id, titulo, tipologia, seccion_ddp, pagina, texto, embedding) VALUES (%s,%s,1,%s,%s,%s,%s,17,%s,%s::vector)",
                            (fid, fuente, None if fuente == "GUIA" else "123", fid,
                             tipologia, seccion, texto, vec))
            comunes = dict(consulta="vida util", vector=vector, umbral=0.7, limite=4)
            g = recuperar._buscar_grupo(cur, **comunes, fuentes=["GUIA"])
            d = recuperar._buscar_grupo(cur, **comunes, fuentes=["DDP"], tipologia="b", seccion="1.3.6")
            assert [x["fragmentoId"] for x in g] == ["g"]
            assert [x["fragmentoId"] for x in d] == ["d"]
            assert set(d[0]) == {"fragmentoId", "fuenteTipo", "documentoId", "expedienteId",
                                 "titulo", "seccionDdp", "pagina", "texto", "similitud"}
            assert d[0]["expedienteId"] == "123" and d[0]["similitud"] == 1.0
            cur.execute("ALTER TABLE rag_fragmento ADD COLUMN secciones_ddp text[] NOT NULL DEFAULT '{}'")
            cur.execute("UPDATE rag_fragmento SET secciones_ddp = ARRAY['1.3.6'] WHERE id = 'otra-seccion'")
            d = recuperar._buscar_grupo(cur, **comunes, fuentes=["DDP"], tipologia="b", seccion="1.3.6")
            assert {x["fragmentoId"] for x in d} == {"d", "otra-seccion"}
            assert all(x["seccionDdp"] == "1.3.6" for x in d)
            assert recuperar._buscar_grupo(cur, **comunes, fuentes=["DDP"], tipologia="z", seccion="1.3.6") == []
            cur.execute("UPDATE rag_fragmento SET titulo = 'Central Hidroeléctrica Evaluada' WHERE id = 'd'")
            cur.execute("UPDATE rag_fragmento SET titulo = 'Central Hidroeléctrica Comparable' WHERE id = 'otra-seccion'")
            solo_comparables = recuperar._buscar_grupo(
                cur, **comunes, fuentes=["DDP"], tipologia="b", seccion="1.3.6",
                excluir_proyecto="centralhidroelectricaevaluada", tecnologia="hidroelectric",
            )
            assert [x["fragmentoId"] for x in solo_comparables] == ["otra-seccion"]
        conn.rollback()

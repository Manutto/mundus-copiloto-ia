"""Pruebas del contexto RAG que el Asistente agrega cuando el orquestador no envía fragmentos."""

from rag.contexto import recuperar_para_seccion


def _fragmento(fid, texto="x" * 50):
    return {"fragmentoId": fid, "fuenteTipo": "GUIA", "titulo": "Guía LAT", "pagina": 3,
            "texto": texto, "similitud": 0.8}


def test_busca_con_titulo_y_proyecto_y_filtra_ddp_por_seccion(monkeypatch):
    monkeypatch.setenv("RAG_K_GUIA", "2")
    monkeypatch.setenv("RAG_K_DDP", "1")
    llamadas = []

    def buscador(consulta, **kw):
        llamadas.append((consulta, kw))
        return [_fragmento("a"), _fragmento("b", "y" * 5000)]

    frags = recuperar_para_seccion(codigo="1.3.6", titulo="Vida útil", proyecto="LAT 2x220 kV",
                                   buscador=buscador)

    assert llamadas == [("Vida útil. LAT 2x220 kV", {"seccion_ddp": "1.3.6", "k_guia": 2, "k_ddp": 1})]
    assert [f["fragmentoId"] for f in frags] == ["a", "b"]
    assert frags[0] == {"fragmentoId": "a", "titulo": "Guía LAT", "pagina": 3, "texto": "x" * 50}
    assert len(frags[1]["texto"]) == 1200


def test_sin_base_vectorial_redacta_sin_fragmentos(monkeypatch):
    def buscador(consulta, **kw):
        raise ConnectionError("sin base")

    assert recuperar_para_seccion(codigo="1.1", titulo="Objetivo", buscador=buscador) == []


def test_se_puede_desactivar(monkeypatch):
    monkeypatch.setenv("RAG_EN_REDACCION", "false")

    def buscador(consulta, **kw):
        raise AssertionError("no debe buscar")

    assert recuperar_para_seccion(codigo="1.1", titulo="Objetivo", buscador=buscador) == []


def test_k_invalido_usa_el_valor_por_defecto(monkeypatch):
    monkeypatch.setenv("RAG_K_GUIA", "muchos")
    monkeypatch.setenv("RAG_K_DDP", "99")
    vistos = {}

    def buscador(consulta, **kw):
        vistos.update(kw)
        return []

    recuperar_para_seccion(codigo="1.1", titulo="Objetivo", buscador=buscador)
    assert vistos["k_guia"] == 3 and vistos["k_ddp"] == 20

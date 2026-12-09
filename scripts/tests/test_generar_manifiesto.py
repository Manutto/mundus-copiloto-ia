import json

import pytest

import generar_manifiesto as gm


def test_manifiesto_por_defecto_en_ci():
    datos = gm.manifiesto({})
    assert datos["plantillas"] == {"redaccion_seccion": "0.1.0-ejemplo"}
    assert datos["llm"] == {"proveedor": "no-configurado", "modelo": "no-configurado"}
    assert datos["embeddings"] == {"modelo": "intfloat/multilingual-e5-base", "revision": "no-fijada"}
    assert datos["corpus"] == "no-disponible-en-ci"
    assert len(datos["version"]) == 12


def test_manifiesto_usa_la_configuracion_del_entorno():
    datos = gm.manifiesto(
        {"LLM_PROVEEDOR": "fake", "LLM_MODELO": "m1", "EMBEDDING_REVISION": "abc", "CORPUS_HASH": "h1", "GITHUB_SHA": "x"}
    )
    assert datos["llm"] == {"proveedor": "fake", "modelo": "m1"}
    assert datos["embeddings"]["revision"] == "abc"
    assert datos["corpus"] == "h1"


def test_la_version_cambia_con_el_modelo_pero_no_con_el_codigo(monkeypatch):
    monkeypatch.setenv("GITHUB_SHA", "sha1")
    a = gm.manifiesto({"LLM_MODELO": "m1"})
    monkeypatch.setenv("GITHUB_SHA", "sha2")
    b = gm.manifiesto({"LLM_MODELO": "m1"})
    c = gm.manifiesto({"LLM_MODELO": "m2"})
    assert a["codigo"] != b["codigo"]
    assert a["version"] == b["version"]
    assert a["version"] != c["version"]


def test_main_escribe_agente_json(tmp_path, monkeypatch):
    salida = tmp_path / "agente.json"
    monkeypatch.setattr(gm, "SALIDA", salida)
    assert gm.main([]) == 0
    assert json.loads(salida.read_text(encoding="utf-8"))["plantillas"]


def test_main_no_acepta_la_ruta_de_salida():
    with pytest.raises(SystemExit):
        gm.main(["--salida", "../fuera.json"])

import pytest

import agente_comun as ac


def test_variables_ignora_llaves_dobles():
    assert ac.variables_de("Hola {nombre}, {{literal}} y {codigo}") == {"nombre", "codigo"}


def test_llenar_falla_si_falta_una_variable():
    with pytest.raises(ValueError, match="variables sin valor: \\['b'\\]"):
        ac.llenar("{a} {b}", {"a": "1"})


def test_llenar_falla_si_sobra_un_valor():
    with pytest.raises(ValueError, match="valores sin variable: \\['c'\\]"):
        ac.llenar("{a}", {"a": "1", "c": "2"})


def test_llenar_reemplaza_todas_las_variables():
    assert ac.llenar("{a}-{b}", {"a": "x", "b": "y"}) == "x-y"


def test_estimar_tokens_es_conservador():
    assert ac.estimar_tokens("") == 0
    assert ac.estimar_tokens("abc") == 1
    assert ac.estimar_tokens("abcd") == 2


def test_reglas_ausentes_detecta_cada_regla():
    completo = (
        "Es información referencial. No incluyas referencias a fuentes. "
        "Usa solo los datos entregados. No inventes cifras; escribe [PENDIENTE: dato]."
    )
    assert ac.reglas_ausentes(completo) == []
    assert ac.reglas_ausentes(completo.replace("No inventes cifras", "")) == ["sin_cifras_inventadas"]
    assert ac.reglas_ausentes("") == list(ac.REGLAS_MUNDUS)


def test_secciones_dia_y_eia_siguen_el_orden_de_c1():
    dia = ac.secciones_para("DIA")
    eia = ac.secciones_para("EIA")
    assert dia and eia
    orden = [s["codigo"] for s in ac.leer_json(ac.ESTRUCTURA)["secciones"]]
    assert [s["codigo"] for s in dia] == [c for c in orden if c in {s["codigo"] for s in dia}]
    assert all(s["mvp"] for s in dia + eia)


def test_numeracion_eia_usa_codigo_y_titulo_eia():
    seccion = {"codigo": "1.3", "titulo": "DIA", "codigoEia": "1.4", "tituloEia": "EIA"}
    assert ac.numeracion(seccion, "DIA") == ("1.3", "DIA")
    assert ac.numeracion(seccion, "EIA") == ("1.4", "EIA")


def test_describir_campos_segun_estado():
    seccion = {"camposSdi": ["a", "b", "c", "d"]}
    proyecto = {
        "campos": [
            {"codigo": "a", "estado": "DISPONIBLE", "valor": "12", "unidad": "km"},
            {"codigo": "b", "estado": "PENDIENTE", "responsable": "Titular", "fechaEntrega": "2026-12-15"},
            {"codigo": "c", "estado": "NO_APLICA"},
        ]
    }
    catalogo = {"a": {"etiqueta": "Longitud"}}
    assert ac.describir_campos(seccion, proyecto, catalogo).splitlines() == [
        "- Longitud: 12 km",
        "- b: [PENDIENTE: lo entrega Titular el 2026-12-15]",
        "- c: no aplica",
        "- d: sin información en la SDI",
    ]


def test_armar_prompts_con_el_caso_de_ejemplo():
    caso = ac.casos()[0]
    plantilla = ac.plantilla_de("redaccion_seccion")
    prompts = ac.armar_prompts(caso["proyecto"], plantilla, ["fragmento de prueba"])
    assert [p["codigo"] for p in prompts] == [str(s) for s in caso["esperado"]["secciones"]]
    assert all(caso["proyecto"]["nombre"] in p["texto"] for p in prompts)
    assert all("[1] fragmento de prueba" in p["texto"] for p in prompts)


def test_fragmentos_peor_caso_toma_los_mas_largos():
    largos = sorted((f["texto"] for f in ac.leer_jsonl(ac.CORPUS)), key=len, reverse=True)
    assert ac.fragmentos_peor_caso(2) == largos[:2]


def test_ruta_en_repo_acepta_rutas_dentro_del_repo(monkeypatch):
    monkeypatch.delenv("RUNNER_TEMP")
    monkeypatch.chdir(ac.RAIZ)
    assert ac.ruta_en_repo("finops/estimacion.json") == (ac.RAIZ / "finops" / "estimacion.json").resolve()
    assert ac.ruta_en_repo(ac.RAIZ / "agente.json") == (ac.RAIZ / "agente.json").resolve()


def test_ruta_en_repo_acepta_rutas_dentro_de_runner_temp(runner_temp):
    assert ac.ruta_en_repo(runner_temp / "finops-base.json") == (runner_temp / "finops-base.json").resolve()


@pytest.mark.parametrize("ruta", ["../fuera.json", "finops/../../fuera.json"])
def test_ruta_en_repo_rechaza_rutas_que_salen_del_repo(monkeypatch, ruta):
    monkeypatch.delenv("RUNNER_TEMP")
    monkeypatch.chdir(ac.RAIZ)
    with pytest.raises(ValueError, match="fuera del repo"):
        ac.ruta_en_repo(ruta)


def test_ruta_en_repo_rechaza_rutas_fuera_de_runner_temp(tmp_path, monkeypatch):
    monkeypatch.setenv("RUNNER_TEMP", str(tmp_path / "runner"))
    with pytest.raises(ValueError):
        ac.ruta_en_repo(tmp_path / "fuera.json")

import json
from datetime import date

import pytest

import agente_comun as ac
import estimar_costo as ec

PRECIOS = {
    "modelo_redaccion": "m1",
    "modelos": [
        {"modelo": "m1", "moneda": "USD", "entrada_por_millon": 2.0, "salida_por_millon": 10.0,
         "fecha_consulta": "2026-12-01"}
    ],
}
PRESUPUESTOS = {
    "moneda": "USD", "por_proyecto": 1.0, "proyectos_por_mes": 4, "rag_k": 2,
    "tokens_entrada_max_por_seccion": 1000, "alza_maxima_vs_main": 0.20,
    "max_tokens_salida": {"por_defecto": 100, "por_seccion": {"1.3.6": 300}},
}


def test_max_tokens_por_seccion_o_por_defecto():
    assert ec.max_tokens(PRESUPUESTOS, "1.3.6") == 300
    assert ec.max_tokens(PRESUPUESTOS, "1.2.1") == 100


def test_estimar_aplica_la_formula_de_costo(monkeypatch):
    prompts = [{"seccion": "1.3.6", "codigo": "1.3.6", "texto": "x" * 3000},
               {"seccion": "1.2.1", "codigo": "1.2.1", "texto": "x" * 300}]
    monkeypatch.setattr(ac, "armar_prompts", lambda *a: prompts)
    plantilla = {"version": "1", "ejemplo": False}
    estimacion = ec.estimar(PRECIOS, PRESUPUESTOS, plantilla, [{"id": "c1", "proyecto": {}}], [])
    caso = estimacion["por_caso"][0]
    assert (caso["tokens_entrada"], caso["tokens_salida"]) == (1100, 400)
    # 1100 × 2 / 1e6 + 400 × 10 / 1e6
    assert caso["costo"] == pytest.approx(0.0062)
    assert estimacion["costo_mensual"] == pytest.approx(0.0248)
    assert estimacion["ejemplo"] is False


def test_estimar_toma_el_caso_mas_caro(monkeypatch):
    largos = {"corto": 30, "largo": 3000}
    monkeypatch.setattr(ac, "armar_prompts", lambda p, *a: [{"seccion": "s", "codigo": "s", "texto": "x" * largos[p]}])
    casos = [{"id": "a", "proyecto": "corto"}, {"id": "b", "proyecto": "largo"}]
    estimacion = ec.estimar(PRECIOS, PRESUPUESTOS, {"version": "1"}, casos, [])
    assert estimacion["costo_por_proyecto"] == max(c["costo"] for c in estimacion["por_caso"])


def test_estimar_falla_si_las_monedas_no_coinciden():
    with pytest.raises(ValueError, match="moneda"):
        ec.estimar(PRECIOS, {**PRESUPUESTOS, "moneda": "CLP"}, {"version": "1"}, [], [])


def test_revisar_falla_si_supera_el_presupuesto():
    errores, _ = ec.revisar({"costo_por_proyecto": 1.5, "moneda": "USD"}, PRESUPUESTOS, None, set())
    assert errores and "supera el presupuesto" in errores[0]


def test_revisar_sin_base_solo_avisa():
    errores, avisos = ec.revisar({"costo_por_proyecto": 0.5, "moneda": "USD"}, PRESUPUESTOS, None, set())
    assert errores == [] and "sin estimación de main" in avisos[0]


def test_revisar_falla_si_sube_mas_de_20_por_ciento_sin_etiqueta():
    estimacion = {"costo_por_proyecto": 0.13, "moneda": "USD"}
    errores, _ = ec.revisar(estimacion, PRESUPUESTOS, {"costo_por_proyecto": 0.10}, set())
    assert errores and "costo-aprobado" in errores[0]
    assert estimacion["alza_vs_main"] == pytest.approx(0.3)


def test_revisar_acepta_el_alza_con_la_etiqueta():
    errores, avisos = ec.revisar(
        {"costo_por_proyecto": 0.13, "moneda": "USD"}, PRESUPUESTOS, {"costo_por_proyecto": 0.10}, {"costo-aprobado"}
    )
    assert errores == [] and "aprobado" in avisos[0]


def test_revisar_acepta_un_alza_dentro_del_margen():
    errores, _ = ec.revisar({"costo_por_proyecto": 0.115, "moneda": "USD"}, PRESUPUESTOS, {"costo_por_proyecto": 0.10}, set())
    assert errores == []


def test_avisa_si_el_precio_tiene_mas_de_30_dias():
    assert ec.avisos_de_precios(PRECIOS, date(2026, 12, 31)) == []
    assert "hace 31 días" in ec.avisos_de_precios(PRECIOS, date(2027, 1, 1))[0]


def test_main_con_el_contenido_del_repo(tmp_path):
    salida = tmp_path / "estimacion.json"
    assert ec.main(["--salida", str(salida), "--hoy", "2026-12-04"]) == 0
    datos = json.loads(salida.read_text(encoding="utf-8"))
    assert datos["ejemplo"] is True
    assert datos["por_caso"][0]["secciones"] == 26


def test_main_falla_si_sube_respecto_de_main(tmp_path):
    base = tmp_path / "base.json"
    base.write_text(json.dumps({"costo_por_proyecto": 0.0001}), encoding="utf-8")
    assert ec.main(["--salida", str(tmp_path / "e.json"), "--base", str(base), "--hoy", "2026-12-04"]) == 1
    assert ec.main(["--salida", str(tmp_path / "e.json"), "--base", str(base), "--hoy", "2026-12-04",
                    "--etiquetas", "otra,costo-aprobado"]) == 0


def test_main_rechaza_una_salida_fuera_del_repo(tmp_path, monkeypatch):
    monkeypatch.setenv("RUNNER_TEMP", str(tmp_path / "runner"))
    with pytest.raises(SystemExit) as salida:
        ec.main(["--salida", str(tmp_path / "fuera.json")])
    assert salida.value.code == 2
    assert not (tmp_path / "fuera.json").exists()


def test_main_falla_si_la_base_no_existe(tmp_path, capsys):
    salida = tmp_path / "e.json"
    codigo = ec.main(["--salida", str(salida), "--base", str(tmp_path / "no-existe.json"), "--hoy", "2026-12-04"])
    assert codigo == 1
    assert "::error::No existe la estimación de main" in capsys.readouterr().out
    assert not salida.exists()


def test_main_compara_con_una_base_valida(tmp_path):
    actual = tmp_path / "actual.json"
    assert ec.main(["--salida", str(actual), "--hoy", "2026-12-04"]) == 0
    salida = tmp_path / "e.json"
    assert ec.main(["--salida", str(salida), "--base", str(actual), "--hoy", "2026-12-04"]) == 0
    assert json.loads(salida.read_text(encoding="utf-8"))["alza_vs_main"] == 0.0


def test_main_escribe_una_sola_seccion_en_el_resumen_del_job(tmp_path, monkeypatch):
    resumen = tmp_path / "resumen.md"
    monkeypatch.setenv("GITHUB_STEP_SUMMARY", str(resumen))
    assert ec.main(["--salida", str(tmp_path / "e.json"), "--hoy", "2026-12-04"]) == 0
    assert resumen.read_text(encoding="utf-8").count("### Estimación de costo del LLM (FinOps)") == 1

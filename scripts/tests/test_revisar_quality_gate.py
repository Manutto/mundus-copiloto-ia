import datetime as dt
import urllib.error

import revisar_quality_gate as q

SERVIDOR = "https://sonarcloud.io"
ANTES = lambda: dt.date(2026, 12, 18)  # noqa: E731 · último día de la regla transitoria
DESPUES = lambda: dt.date(2026, 12, 19)  # noqa: E731


def reporte(tmp_path, contenido=None):
    ruta = tmp_path / "report-task.txt"
    ruta.write_text(contenido if contenido is not None else
                    f"serverUrl={SERVIDOR}\nceTaskId=T1\ndashboardUrl={SERVIDOR}/dashboard?id=p\n",
                    encoding="utf-8")
    return ruta


def api(estado_qg="OK", estado_tarea="SUCCESS", condiciones=()):
    def pedir(url):
        if url == f"{SERVIDOR}/api/ce/task?id=T1":
            return {"task": {"status": estado_tarea, "analysisId": "A1"}}
        if url == f"{SERVIDOR}/api/qualitygates/project_status?analysisId=A1":
            return {"projectStatus": {"status": estado_qg, "conditions": list(condiciones)}}
        raise urllib.error.URLError(f"404 {url}")
    return pedir


COBERTURA = {"status": "ERROR", "metricKey": "new_coverage", "comparator": "LT",
             "errorThreshold": "80", "actualValue": "23.4"}
DUPLICACION_OK = {"status": "OK", "metricKey": "new_duplicated_lines_density", "comparator": "GT",
                  "errorThreshold": "3", "actualValue": "1.0"}


def test_sin_reporte_falla_siempre(tmp_path):
    codigo, mensajes = q.revisar(tmp_path / "no-existe.txt", "failure", ANTES, api())
    assert codigo == 1 and "no llegó a subir" in mensajes[0]


def test_reporte_sin_tarea_falla(tmp_path):
    codigo, _ = q.revisar(reporte(tmp_path, "serverUrl=x\n"), "failure", ANTES, api())
    assert codigo == 1


def test_servidor_distinto_falla_sin_pedir_nada(tmp_path):
    llamadas = []
    contenido = "serverUrl=https://otro.example.com\nceTaskId=T1\n"
    codigo, mensajes = q.revisar(reporte(tmp_path, contenido), "success", ANTES, llamadas.append)
    assert codigo == 1 and mensajes[0].startswith("::error::") and "https://otro.example.com" in mensajes[0]
    assert llamadas == []


def test_constante_del_servidor():
    assert q.SERVIDOR == SERVIDOR


def test_quality_gate_en_verde(tmp_path):
    assert q.revisar(reporte(tmp_path), "success", DESPUES, api())[0] == 0


def test_verde_pero_escaner_fallido_falla(tmp_path):
    codigo, mensajes = q.revisar(reporte(tmp_path), "failure", ANTES, api())
    assert codigo == 1 and "otra causa" in mensajes[0]


def test_rojo_hasta_el_18_solo_avisa_con_las_condiciones(tmp_path):
    codigo, mensajes = q.revisar(reporte(tmp_path), "failure", ANTES,
                                 api("ERROR", condiciones=[COBERTURA, DUPLICACION_OK]))
    assert codigo == 0
    assert mensajes[0].startswith("::warning::")
    assert "new_coverage = 23.4 (falla si < 80)" in mensajes[0]
    assert "duplicated" not in mensajes[0]


def test_rojo_desde_el_19_falla(tmp_path):
    codigo, mensajes = q.revisar(reporte(tmp_path), "failure", DESPUES, api("ERROR", condiciones=[COBERTURA]))
    assert codigo == 1 and mensajes[0].startswith("::error::") and "new_coverage" in mensajes[0]


def test_analisis_no_procesado_falla(tmp_path):
    assert q.revisar(reporte(tmp_path), "failure", ANTES, api(estado_tarea="FAILED"))[0] == 1


def test_api_sin_respuesta_falla(tmp_path):
    def caida(url):
        raise urllib.error.URLError("sin red")
    codigo, mensajes = q.revisar(reporte(tmp_path), "failure", ANTES, caida)
    assert codigo == 1 and "No se pudo consultar" in mensajes[0]


def test_estado_inesperado_falla(tmp_path):
    assert q.revisar(reporte(tmp_path), "success", ANTES, api("NONE"))[0] == 1


def test_main_escribe_el_resumen(tmp_path, monkeypatch):
    resumen = tmp_path / "resumen.md"
    monkeypatch.setenv("GITHUB_STEP_SUMMARY", str(resumen))
    monkeypatch.chdir(tmp_path)  # sin .scannerwork/report-task.txt
    codigo = q.main(["--escaneo", "failure"])
    assert codigo == 1 and "### SonarCloud" in resumen.read_text(encoding="utf-8")


def test_main_no_acepta_ruta_de_reporte():
    import pytest
    with pytest.raises(SystemExit):
        q.main(["--escaneo", "success", "--reporte", "../otro.txt"])

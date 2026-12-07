"""Decide el resultado del job `sonar` según el Quality Gate, con la regla transitoria del DAS 7.

El escáner corre con `-Dsonar.qualitygate.wait=true` y `continue-on-error`, así que su paso termina
igual si falla el Quality Gate o si falla por otra causa. Este script lo distingue:

- Sin `.scannerwork/report-task.txt`, el escáner no llegó a subir el análisis (token, análisis
  automático encendido, configuración): falla siempre.
- Con el análisis procesado, pide el estado del Quality Gate a la API de SonarCloud
  (`api/ce/task` y `api/qualitygates/project_status`), siempre en SERVIDOR: el serverUrl del
  reporte no se usa para pedir nada (el token solo viaja a SonarCloud), y si no coincide, falla:
  - OK: termina en verde (salvo que el escáner haya fallado por otra causa);
  - ERROR: hasta el 2026-12-18 inclusive (hora de Chile) avisa con las condiciones que fallaron y
    termina en verde; desde el 2026-12-19 falla.
- Si la API no responde o el análisis no terminó bien, falla.

Uso (desde la raíz del repo): python scripts/revisar_quality_gate.py --escaneo <success|failure>
El reporte se lee siempre de REPORTE: la ruta no se recibe por la línea de comandos.
Lee el token de SONAR_TOKEN (nunca lo imprime). Devuelve 1 si el job debe fallar.
"""

from __future__ import annotations

import argparse
import base64
import datetime as dt
import json
import os
import sys
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path
from typing import Callable

REPORTE = Path(".scannerwork/report-task.txt")
SERVIDOR = "https://sonarcloud.io"  # único destino de las peticiones con SONAR_TOKEN
FIN_TRANSITORIA = dt.date(2026, 12, 18)  # último día en que un Quality Gate en rojo solo avisa
ZONA = "America/Santiago"
COMPARADORES = {"LT": "<", "GT": ">"}


def leer_reporte(ruta: Path) -> dict[str, str]:
    """Lee el report-task.txt del escáner (líneas clave=valor)."""
    datos = {}
    for linea in ruta.read_text(encoding="utf-8").splitlines():
        clave, _, valor = linea.partition("=")
        if clave:
            datos[clave.strip()] = valor.strip()
    return datos


def pedir_json(url: str) -> dict:
    token = os.environ.get("SONAR_TOKEN", "")
    solicitud = urllib.request.Request(url)
    credencial = base64.b64encode(f"{token}:".encode()).decode()
    solicitud.add_header("Authorization", f"Basic {credencial}")
    with urllib.request.urlopen(solicitud, timeout=30) as respuesta:
        return json.load(respuesta)


def hoy_en_chile() -> dt.date:
    from zoneinfo import ZoneInfo

    return dt.datetime.now(ZoneInfo(ZONA)).date()


def describir(condicion: dict) -> str:
    comparador = COMPARADORES.get(condicion.get("comparator", ""), condicion.get("comparator", "?"))
    return (f"{condicion.get('metricKey', '?')} = {condicion.get('actualValue', '?')} "
            f"(falla si {comparador} {condicion.get('errorThreshold', '?')})")


def revisar(reporte: Path, escaneo: str, hoy: Callable[[], dt.date],
            pedir: Callable[[str], dict] = pedir_json) -> tuple[int, list[str]]:
    """Devuelve (código de salida, mensajes para el log de GitHub Actions)."""
    if not reporte.is_file():
        return 1, ["::error::El escáner no llegó a subir el análisis (no existe "
                   f"{reporte}). Causa probable: SONAR_TOKEN inválido o sin permiso de análisis, "
                   "análisis automático de SonarCloud encendido o un error en sonar-project.properties. "
                   "Revisa la salida del paso 'Sonar · análisis y Quality Gate'."]
    datos = leer_reporte(reporte)
    servidor, tarea = datos.get("serverUrl", ""), datos.get("ceTaskId", "")
    panel = datos.get("dashboardUrl", SERVIDOR)
    if not servidor or not tarea:
        return 1, [f"::error::{reporte} no trae serverUrl ni ceTaskId: no se puede revisar el Quality Gate."]
    if servidor.rstrip("/") != SERVIDOR:
        return 1, [f"::error::{reporte} trae serverUrl={servidor}, distinto de {SERVIDOR}: no se consulta "
                   "el Quality Gate para no enviar SONAR_TOKEN a otro servidor. Revisa sonar-project.properties "
                   "y la configuración del escáner."]
    try:
        estado_tarea = pedir(f"{SERVIDOR}/api/ce/task?id={urllib.parse.quote(tarea)}")["task"]
        if estado_tarea.get("status") != "SUCCESS":
            return 1, [f"::error::SonarCloud no terminó de procesar el análisis (estado "
                       f"{estado_tarea.get('status')}). Revisa {panel}."]
        analisis = urllib.parse.quote(estado_tarea["analysisId"])
        proyecto = pedir(f"{SERVIDOR}/api/qualitygates/project_status?analysisId={analisis}")["projectStatus"]
    except (urllib.error.URLError, KeyError, ValueError) as ex:
        return 1, [f"::error::No se pudo consultar el Quality Gate en SonarCloud ({ex}). Revisa {panel}."]

    estado = proyecto.get("status")
    if estado == "OK":
        if escaneo != "success":
            return 1, ["::error::El Quality Gate está en verde, pero el escáner falló por otra causa. "
                       "Revisa la salida del paso 'Sonar · análisis y Quality Gate'."]
        return 0, [f"Quality Gate en verde: {panel}"]
    if estado != "ERROR":
        return 1, [f"::error::Estado del Quality Gate inesperado ({estado}). Revisa {panel}."]

    fallidas = [describir(c) for c in proyecto.get("conditions", []) if c.get("status") == "ERROR"]
    detalle = "; ".join(fallidas) or "sin detalle de condiciones"
    if hoy() <= FIN_TRANSITORIA:
        return 0, [f"::warning::Quality Gate en rojo (regla transitoria hasta el "
                   f"{FIN_TRANSITORIA:%d-%m-%Y}, DAS 7: solo avisa). Condiciones que fallaron: {detalle}. "
                   f"Panel: {panel}"]
    return 1, [f"::error::Quality Gate en rojo. Condiciones que fallaron: {detalle}. Corrige lo que "
               f"marca el panel sin bajar umbrales ni agregar exclusiones (DAS 7): {panel}"]


def main(argv: list[str] | None = None) -> int:
    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(encoding="utf-8")
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--escaneo", required=True, help="outcome del paso del escáner (success o failure)")
    args = parser.parse_args(argv)
    codigo, mensajes = revisar(REPORTE, args.escaneo, hoy_en_chile)
    for mensaje in mensajes:
        print(mensaje)
    resumen = os.environ.get("GITHUB_STEP_SUMMARY")
    if resumen:
        with open(resumen, "a", encoding="utf-8") as archivo:
            archivo.write("### SonarCloud\n\n" + "\n".join(m.split("::")[-1] for m in mensajes) + "\n")
    return codigo


if __name__ == "__main__":
    sys.exit(main())

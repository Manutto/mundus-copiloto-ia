"""Evaluación nivel 1 del agente, determinista (DAS, sección 5.3, con la regla transitoria D26).

Por cada caso de eval/casos/:
1. Entrada: el backend acepta el proyecto como versión 1 (POST /api/mundus/proyectos).
2. Prompts: con la versión guardada, la plantilla de redacción arma un prompt por cada sección MVP
   de C1, en el orden de C1 y con las reglas de Mundus; las secciones son las del ground truth.
3. D26, chequeos escritos que se vuelven obligatorios cuando exista /llm o desde el 16-12-2026
   (--completo): genera el pre-informe con LLM_PROVEEDOR=fake y revisa que
   - el Word abra, tenga la marca "información referencial" y no tenga referencias a fuentes;
   - el Excel de faltantes tenga las columnas de la SDI y cada Pendiente con responsable y plazo;
   - la generación quede registrada con la versión del agente.
   Sin --completo se informan como "pendiente (D26)" y no hacen fallar el job.

Las rutas del pre-informe siguen docs/plan/PLAN_TRABAJO.md (I5); si cambian, se ajustan aquí.

Uso: python scripts/evaluar_nivel1.py --api http://localhost:8080 [--completo]
"""

from __future__ import annotations

import argparse
import json
import os
import re
import sys
import tempfile
import time
import urllib.error
import urllib.request
from datetime import date, datetime
from pathlib import Path

import agente_comun as ac

OK, FALLA, PENDIENTE = "ok", "falla", "pendiente (D26)"
COLUMNAS_EXCEL = ("Estado", "Observación", "Responsable", "Plazo")
MARCA_REFERENCIAL = "información referencial"
# Formas habituales de citar una fuente; Mundus pidió que el texto no tenga referencias a fuentes.
PATRONES_FUENTES = [
    re.compile(r"\bfuentes?\s*:", re.I),
    re.compile(r"https?://", re.I),
    re.compile(r"\[\d+\]"),
    re.compile(r"\bseg[uú]n (la|el) (gu[ií]a|criterio|documento)\b", re.I),
    re.compile(r"\bp[áa]g(ina)?\.?\s*\d+", re.I),
]
ESPERA_MAXIMA_S = 600


# --- HTTP (una sola función, para poder reemplazarla en las pruebas) -----------------------------

def pedir(metodo: str, url: str, cuerpo: dict | None = None) -> tuple[int, bytes]:
    datos = json.dumps(cuerpo).encode("utf-8") if cuerpo is not None else None
    solicitud = urllib.request.Request(url, data=datos, method=metodo)
    solicitud.add_header("Accept", "application/json")
    if datos is not None:
        solicitud.add_header("Content-Type", "application/json")
    try:
        with urllib.request.urlopen(solicitud, timeout=120) as respuesta:
            return respuesta.status, respuesta.read()
    except urllib.error.HTTPError as error:
        return error.code, error.read()


# --- Chequeos que se pueden hacer hoy ------------------------------------------------------------

def chequear_creacion(status: int, creado: dict) -> list[str]:
    errores = []
    if status != 201:
        errores.append(f"el backend respondió {status} al crear el proyecto (se esperaba 201)")
        return errores
    if creado.get("version") != 1:
        errores.append(f"se esperaba la versión 1 y llegó {creado.get('version')}")
    if creado.get("motivoCambio") != "CREACION":
        errores.append(f"la v1 debe tener motivo CREACION y tiene {creado.get('motivoCambio')}")
    if not isinstance(creado.get("proyectoId"), int):
        errores.append("la respuesta no trae proyectoId")
    return errores


def chequear_prompts(esperadas: list[str], prompts: list[dict]) -> list[str]:
    errores = []
    obtenidas = [p["codigo"] for p in prompts]
    if obtenidas != [str(s) for s in esperadas]:
        errores.append(f"secciones u orden distintos de C1: se esperaban {esperadas} y se armaron {obtenidas}")
    for p in prompts:
        if ausentes := ac.reglas_ausentes(p["texto"]):
            errores.append(f"el prompt de la sección {p['codigo']} no incluye las reglas {ausentes}")
    return errores


# --- Chequeos D26 (Word, Excel y registro de la generación) --------------------------------------

def texto_del_word(ruta: Path) -> str:
    import docx  # python-docx

    documento = docx.Document(str(ruta))
    partes = [p.text for p in documento.paragraphs]
    for tabla in documento.tables:
        partes += [celda.text for fila in tabla.rows for celda in fila.cells]
    for seccion in documento.sections:
        partes += [p.text for p in seccion.header.paragraphs]
    return "\n".join(partes)


def chequear_word(ruta: Path) -> list[str]:
    try:
        texto = texto_del_word(ruta)
    except Exception as ex:  # cualquier error al abrir significa que el Word no es válido
        return [f"el Word no abre: {ex}"]
    errores = []
    if MARCA_REFERENCIAL not in texto.lower():
        errores.append(f"el Word no tiene la marca '{MARCA_REFERENCIAL}'")
    for patron in PATRONES_FUENTES:
        if m := patron.search(texto):
            errores.append(f"el Word tiene una referencia a fuentes: '{m.group(0)}'")
    return errores


def normalizar_plazo(valor) -> str:
    if isinstance(valor, (datetime, date)):
        return valor.strftime("%Y-%m-%d")
    return str(valor or "").strip()


def chequear_excel(ruta: Path, pendientes: list[dict], etiquetas: dict[str, str]) -> list[str]:
    import openpyxl

    try:
        libro = openpyxl.load_workbook(ruta, read_only=True, data_only=True)
        try:
            filas = [list(f) for f in libro.active.iter_rows(values_only=True)]
        finally:
            libro.close()  # en modo read_only el archivo queda abierto hasta cerrarlo
    except Exception as ex:
        return [f"el Excel no abre: {ex}"]
    encabezado = next((i for i, f in enumerate(filas) if any(str(c or "").startswith("Estado") for c in f)), None)
    if encabezado is None:
        return ["el Excel no tiene la fila de encabezado de la SDI"]
    titulos = [str(c or "").strip() for c in filas[encabezado]]
    columnas = {}
    for nombre in COLUMNAS_EXCEL:
        indice = next((i for i, t in enumerate(titulos) if t.startswith(nombre)), None)
        if indice is None:
            return [f"falta la columna '{nombre}' en el Excel de faltantes"]
        columnas[nombre] = indice
    texto_filas = [[str(c or "").strip() for c in f] for f in filas[encabezado + 1:]]
    errores = []
    for p in pendientes:
        etiqueta = etiquetas.get(p["codigo"], p["codigo"])
        fila = next((f for f in texto_filas if etiqueta in f or p["codigo"] in f), None)
        if fila is None:
            errores.append(f"el Pendiente '{etiqueta}' no está en el Excel de faltantes")
            continue
        original = filas[encabezado + 1 + texto_filas.index(fila)]
        if fila[columnas["Responsable"]] != p["responsable"]:
            errores.append(f"'{etiqueta}': responsable {fila[columnas['Responsable']]!r}, se esperaba {p['responsable']!r}")
        if normalizar_plazo(original[columnas["Plazo"]]) != str(p["plazo"]):
            errores.append(f"'{etiqueta}': plazo {original[columnas['Plazo']]!r}, se esperaba {p['plazo']!r}")
    return errores


def chequear_registro(preinforme: dict) -> list[str]:
    if not preinforme.get("versionAgente"):
        return ["la generación no quedó registrada con la versión del agente (versionAgente)"]
    return []


def generar_preinforme(api: str, proyecto_id: int, carpeta: Path) -> tuple[dict, Path, Path]:
    status, cuerpo = pedir("POST", f"{api}/api/mundus/proyectos/{proyecto_id}/preinformes", {})
    if status not in (200, 201, 202):
        raise RuntimeError(f"POST preinformes respondió {status}: {cuerpo[:300]!r}")
    preinforme = json.loads(cuerpo)
    limite = time.monotonic() + ESPERA_MAXIMA_S
    while preinforme.get("estado") == "GENERANDO":
        if time.monotonic() > limite:
            raise RuntimeError(f"el pre-informe sigue GENERANDO después de {ESPERA_MAXIMA_S} s")
        time.sleep(2)
        status, cuerpo = pedir("GET", f"{api}/api/mundus/preinformes/{preinforme['id']}")
        preinforme = json.loads(cuerpo)
    rutas = []
    for sufijo, nombre in (("docx", "preinforme.docx"), ("faltantes.xlsx", "faltantes.xlsx")):
        status, cuerpo = pedir("GET", f"{api}/api/mundus/preinformes/{preinforme['id']}/{sufijo}")
        if status != 200:
            raise RuntimeError(f"GET {sufijo} respondió {status}")
        ruta = carpeta / nombre
        ruta.write_bytes(cuerpo)
        rutas.append(ruta)
    return preinforme, rutas[0], rutas[1]


# --- Orquestación ---------------------------------------------------------------------------------

def evaluar_caso(api: str, caso: dict, completo: bool) -> dict:
    chequeos = {}
    status, cuerpo = pedir("POST", f"{api}/api/mundus/proyectos", caso["proyecto"])
    creado = json.loads(cuerpo) if cuerpo else {}
    chequeos["entrada_v1"] = chequear_creacion(status, creado)
    if chequeos["entrada_v1"]:
        return resultado(caso, chequeos)

    status, cuerpo = pedir("GET", f"{api}/api/mundus/proyectos/{creado['proyectoId']}")
    vigente = json.loads(cuerpo)
    presupuestos = ac.leer_yaml(ac.PRESUPUESTOS)
    prompts = ac.armar_prompts(
        vigente, ac.plantilla_de("redaccion_seccion"), ac.fragmentos_peor_caso(presupuestos["rag_k"])
    )
    chequeos["prompts_orden_c1"] = chequear_prompts(caso["esperado"]["secciones"], prompts)

    if not completo:
        for nombre in ("word", "excel_faltantes", "registro_version_agente"):
            chequeos[nombre] = None
        return resultado(caso, chequeos)
    etiquetas = {c["codigo"]: c["etiqueta"] for c in ac.leer_json(ac.CATALOGO)["campos"]}
    with tempfile.TemporaryDirectory() as carpeta:
        try:
            preinforme, word, excel = generar_preinforme(api, creado["proyectoId"], Path(carpeta))
        except (RuntimeError, ValueError, KeyError) as ex:
            chequeos["generacion"] = [str(ex)]
            return resultado(caso, chequeos)
        chequeos["word"] = chequear_word(word)
        chequeos["excel_faltantes"] = chequear_excel(excel, caso["esperado"]["pendientes"], etiquetas)
        chequeos["registro_version_agente"] = chequear_registro(preinforme)
    return resultado(caso, chequeos)


def resultado(caso: dict, chequeos: dict) -> dict:
    estados = {n: (PENDIENTE if e is None else FALLA if e else OK) for n, e in chequeos.items()}
    return {
        "caso": caso["id"],
        "ejemplo": caso.get("ejemplo") is True,
        "chequeos": estados,
        "errores": {n: e for n, e in chequeos.items() if e},
    }


def main(argv: list[str] | None = None) -> int:
    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(encoding="utf-8")
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--api", default="http://localhost:8080")
    parser.add_argument("--completo", action="store_true", default=os.getenv("NIVEL1_COMPLETO") == "1")
    parser.add_argument("--salida", type=ac.ruta_en_repo, default=ac.RAIZ / "eval" / "resultados" / "nivel1.json")
    args = parser.parse_args(argv)

    resultados = [evaluar_caso(args.api.rstrip("/"), caso, args.completo) for caso in ac.casos()]
    args.salida.parent.mkdir(parents=True, exist_ok=True)
    args.salida.write_text(
        json.dumps({"completo": args.completo, "casos": resultados}, ensure_ascii=False, indent=2), encoding="utf-8"
    )
    fallas = 0
    for r in resultados:
        print(f"Caso {r['caso']}{' (ejemplo)' if r['ejemplo'] else ''}:")
        for nombre, estado in r["chequeos"].items():
            print(f"  {estado:16} {nombre}")
            for error in r["errores"].get(nombre, []):
                print(f"      - {error}")
            fallas += estado == FALLA
    if not args.completo:
        print("Chequeos D26 pendientes: se vuelven obligatorios cuando exista /llm o desde el 2026-12-16.")
    return 1 if fallas else 0


if __name__ == "__main__":
    sys.exit(main())

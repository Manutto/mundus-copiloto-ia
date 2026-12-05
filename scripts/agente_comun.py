"""Funciones comunes de los scripts del agente (DAS, secciones 2.3, 5 y 12).

Arman el prompt de cada sección de C1 con la misma lógica en la validación de plantillas, la
estimación de costo y la evaluación nivel 1, para que los tres midan lo mismo.
"""

from __future__ import annotations

import json
import os
import math
import string
from pathlib import Path

import yaml

RAIZ = Path(__file__).resolve().parents[1]
PLANTILLAS = RAIZ / "Asistente" / "plantillas"
ESTRUCTURA = RAIZ / "Backend" / "src" / "main" / "resources" / "sdi" / "estructura_ddp.json"
CATALOGO = RAIZ / "Backend" / "src" / "main" / "resources" / "sdi" / "catalogo_sdi.json"
CASOS = RAIZ / "eval" / "casos"
CORPUS = RAIZ / "eval" / "rag" / "corpus_prueba.jsonl"
PRECIOS = RAIZ / "eval" / "precios.yaml"
PRESUPUESTOS = RAIZ / "eval" / "presupuestos.yaml"

# Mientras I4 no fije el proveedor no hay tokenizador oficial: se usa una estimación conservadora
# de 1 token cada 3 caracteres (el español suele rendir entre 3 y 4 caracteres por token, así que
# 3 sobreestima). Cuando exista el contador del modelo, se reemplaza esta función (DAS 12.3).
CARACTERES_POR_TOKEN = 3

# Reglas de Mundus (respuestas del cliente): cada una debe aparecer en el texto de la plantilla.
REGLAS_MUNDUS = {
    "referencial": ("información referencial",),
    "sin_fuentes": ("no incluyas referencias a fuentes",),
    "solo_datos_entregados": ("usa solo los datos entregados",),
    "sin_cifras_inventadas": ("no inventes cifras", "[pendiente:"),
}

# Variables que el orquestador entrega a la plantilla de redacción.
VARIABLES_REDACCION = {"codigo", "titulo", "tipo_ingreso", "proyecto", "datos_sdi", "fragmentos"}


def raices_permitidas() -> list[Path]:
    """Carpetas donde los scripts pueden leer o escribir rutas recibidas por argumento.

    El repo y, en GitHub Actions, RUNNER_TEMP (ahí queda la estimación de main, que se calcula
    desde otra copia del repo).
    """
    raices = [RAIZ.resolve()]
    if os.getenv("RUNNER_TEMP"):
        raices.append(Path(os.environ["RUNNER_TEMP"]).resolve())
    return raices


def ruta_en_repo(ruta: str | Path) -> Path:
    """Devuelve la ruta absoluta si queda dentro del repo o de RUNNER_TEMP; si no, ValueError.

    Se usa como `type=` de argparse para --salida y --base (evita escribir o leer fuera del repo).
    """
    resuelta = Path(ruta).resolve()
    if any(resuelta.is_relative_to(raiz) for raiz in raices_permitidas()):
        return resuelta
    raise ValueError(f"la ruta {ruta} queda fuera del repo y de RUNNER_TEMP")


def leer_yaml(ruta: Path) -> dict:
    with ruta.open(encoding="utf-8") as archivo:
        return yaml.safe_load(archivo)


def leer_json(ruta: Path):
    with ruta.open(encoding="utf-8") as archivo:
        return json.load(archivo)


def leer_jsonl(ruta: Path) -> list[dict]:
    with ruta.open(encoding="utf-8") as archivo:
        return [json.loads(linea) for linea in archivo if linea.strip()]


def estimar_tokens(texto: str) -> int:
    return math.ceil(len(texto) / CARACTERES_POR_TOKEN)


def plantillas() -> dict[str, dict]:
    """Plantillas de Asistente/plantillas/, por nombre de archivo."""
    return {ruta.name: leer_yaml(ruta) for ruta in sorted(PLANTILLAS.glob("*.yaml"))}


def plantilla_de(proposito: str) -> dict:
    encontradas = [p for p in plantillas().values() if p.get("proposito") == proposito]
    if len(encontradas) != 1:
        raise ValueError(f"se esperaba una plantilla con proposito '{proposito}', hay {len(encontradas)}")
    return encontradas[0]


def variables_de(texto: str) -> set[str]:
    """Nombres de las variables {x} de una plantilla (las llaves dobles {{ }} son literales)."""
    return {campo for _, campo, _, _ in string.Formatter().parse(texto) if campo is not None}


def llenar(texto: str, valores: dict[str, str]) -> str:
    """Llena la plantilla. Falla si sobra o falta alguna variable (DAS 5.2)."""
    usadas = variables_de(texto)
    faltan = usadas - valores.keys()
    sobran = valores.keys() - usadas
    if faltan or sobran:
        raise ValueError(f"variables sin valor: {sorted(faltan)}; valores sin variable: {sorted(sobran)}")
    return texto.format_map(valores)


def reglas_ausentes(texto: str) -> list[str]:
    minusculas = texto.lower()
    return [regla for regla, frases in REGLAS_MUNDUS.items() if not all(f in minusculas for f in frases)]


def secciones_para(tipo_ingreso: str) -> list[dict]:
    """Secciones MVP de C1 que aplican al tipo de ingreso, en el orden de C1."""
    return [s for s in leer_json(ESTRUCTURA)["secciones"] if s["mvp"] and tipo_ingreso in s["aplicaA"]]


def numeracion(seccion: dict, tipo_ingreso: str) -> tuple[str, str]:
    """Código y título según el tipo de ingreso: una EIA usa codigoEia y tituloEia (C1)."""
    if tipo_ingreso == "EIA":
        return seccion["codigoEia"], seccion["tituloEia"]
    return seccion["codigo"], seccion["titulo"]


def describir_proyecto(proyecto: dict) -> str:
    tipologia = proyecto.get("tipologia") or {}
    return "\n".join(
        [
            f"- Nombre: {proyecto['nombre']}",
            f"- Tipo de ingreso: {proyecto['tipoIngreso']}",
            f"- Tipología (art. 3, literal {tipologia.get('literal')}): {tipologia.get('descripcion') or 'sin descripción'}",
            f"- Regiones: {', '.join(proyecto['regiones'])}",
            f"- Comunas: {', '.join(proyecto['comunas'])}",
        ]
    )


def describir_campos(seccion: dict, proyecto: dict, catalogo: dict[str, dict]) -> str:
    campos = {c["codigo"]: c for c in proyecto["campos"]}
    lineas = []
    for codigo in seccion["camposSdi"]:
        etiqueta = catalogo[codigo]["etiqueta"] if codigo in catalogo else codigo
        campo = campos.get(codigo)
        if campo is None:
            lineas.append(f"- {etiqueta}: sin información en la SDI")
        elif campo["estado"] == "DISPONIBLE":
            unidad = f" {campo['unidad']}" if campo.get("unidad") else ""
            lineas.append(f"- {etiqueta}: {campo['valor']}{unidad}")
        elif campo["estado"] == "PENDIENTE":
            lineas.append(
                f"- {etiqueta}: [PENDIENTE: lo entrega {campo.get('responsable')} el {campo.get('fechaEntrega')}]"
            )
        else:
            lineas.append(f"- {etiqueta}: no aplica")
    return "\n".join(lineas) or "- La SDI no tiene campos para esta sección."


def fragmentos_peor_caso(k: int) -> list[str]:
    """Los k fragmentos más largos del mini-corpus: el peor caso de largo del prompt."""
    textos = sorted((f["texto"] for f in leer_jsonl(CORPUS)), key=len, reverse=True)
    return textos[:k]


def armar_prompts(proyecto: dict, plantilla: dict, fragmentos: list[str]) -> list[dict]:
    """Un prompt por sección MVP de C1, en el orden de C1."""
    catalogo = {c["codigo"]: c for c in leer_json(CATALOGO)["campos"]}
    tipo = proyecto["tipoIngreso"]
    texto_fragmentos = "\n\n".join(f"[{i}] {t}" for i, t in enumerate(fragmentos, 1))
    prompts = []
    for seccion in secciones_para(tipo):
        codigo, titulo = numeracion(seccion, tipo)
        texto = llenar(
            plantilla["plantilla"],
            {
                "codigo": codigo,
                "titulo": titulo,
                "tipo_ingreso": tipo,
                "proyecto": describir_proyecto(proyecto),
                "datos_sdi": describir_campos(seccion, proyecto, catalogo),
                "fragmentos": texto_fragmentos,
            },
        )
        prompts.append({"seccion": seccion["codigo"], "codigo": codigo, "texto": texto})
    return prompts


def casos() -> list[dict]:
    """Casos de eval/casos/*/caso.yaml con su entrada C2 ya cargada."""
    resultado = []
    for ruta in sorted(CASOS.glob("*/caso.yaml")):
        caso = leer_yaml(ruta)
        caso["ruta"] = ruta
        caso["proyecto"] = leer_json(RAIZ / caso["entrada"])
        resultado.append(caso)
    if not resultado:
        raise ValueError(f"no hay casos en {CASOS}")
    return resultado

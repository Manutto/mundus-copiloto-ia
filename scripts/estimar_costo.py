"""Estima el costo del LLM por proyecto sin llamarlo (DAS, sección 12.3).

1. Arma el prompt de cada sección MVP de C1 con la plantilla de redacción, para cada caso de
   eval/casos/, con los k fragmentos más largos del mini-corpus (peor caso).
2. Cuenta los tokens de entrada (estimación conservadora de agente_comun.estimar_tokens) y suma
   como salida el max_tokens de cada sección (peor caso).
3. Multiplica por eval/precios.yaml y obtiene el costo por proyecto (el caso más caro) y el
   costo mensual proyectado (proyectos_por_mes de eval/presupuestos.yaml).

Falla si el costo por proyecto supera el presupuesto, o si sube más que alza_maxima_vs_main
respecto de la estimación de main (--comparar) sin la etiqueta costo-aprobado. También falla si
se pasa --comparar y no existe finops/base.json: en un PR, eso significa que no se pudo estimar
main. Avisa, sin fallar, si la fecha de consulta de un precio tiene más de 30 días.

Escribe siempre en finops/estimacion.json y lee la estimación de main de finops/base.json: las
rutas no se reciben por la línea de comandos (SonarCloud pythonsecurity:S8707).

Uso: python scripts/estimar_costo.py [--comparar] [--etiquetas a,b]
"""

from __future__ import annotations

import argparse
import json
import os
import sys
from datetime import date

import agente_comun as ac

ETIQUETA_APROBACION = "costo-aprobado"
DIAS_PRECIO_VIGENTE = 30


def precio_del_modelo(precios: dict) -> dict:
    nombre = precios["modelo_redaccion"]
    for modelo in precios["modelos"]:
        if modelo["modelo"] == nombre:
            return modelo
    raise ValueError(f"eval/precios.yaml no tiene el modelo de redacción '{nombre}'")


def max_tokens(presupuestos: dict, seccion: str) -> int:
    limites = presupuestos["max_tokens_salida"]
    return (limites.get("por_seccion") or {}).get(seccion, limites["por_defecto"])


def estimar(precios: dict, presupuestos: dict, plantilla: dict, casos: list[dict], fragmentos: list[str]) -> dict:
    modelo = precio_del_modelo(precios)
    if modelo["moneda"] != presupuestos["moneda"]:
        raise ValueError(f"moneda del precio ({modelo['moneda']}) distinta de la del presupuesto ({presupuestos['moneda']})")
    por_caso = []
    for caso in casos:
        prompts = ac.armar_prompts(caso["proyecto"], plantilla, fragmentos)
        entrada = sum(ac.estimar_tokens(p["texto"]) for p in prompts)
        salida = sum(max_tokens(presupuestos, p["seccion"]) for p in prompts)
        costo = (entrada * modelo["entrada_por_millon"] + salida * modelo["salida_por_millon"]) / 1_000_000
        por_caso.append(
            {"caso": caso["id"], "secciones": len(prompts), "tokens_entrada": entrada,
             "tokens_salida": salida, "costo": round(costo, 6)}
        )
    por_proyecto = max(c["costo"] for c in por_caso)
    return {
        "modelo": modelo["modelo"],
        "moneda": modelo["moneda"],
        "plantilla_version": plantilla["version"],
        "rag_k": presupuestos["rag_k"],
        "por_caso": por_caso,
        "costo_por_proyecto": round(por_proyecto, 6),
        "costo_mensual": round(por_proyecto * presupuestos["proyectos_por_mes"], 6),
        "presupuesto_por_proyecto": presupuestos["por_proyecto"],
        "ejemplo": any(x.get("ejemplo") is True for x in (precios, presupuestos, plantilla)),
    }


def revisar(estimacion: dict, presupuestos: dict, base: dict | None, etiquetas: set[str]) -> tuple[list[str], list[str]]:
    """Devuelve (errores, avisos)."""
    errores, avisos = [], []
    if estimacion["costo_por_proyecto"] > presupuestos["por_proyecto"]:
        errores.append(
            f"el costo estimado por proyecto ({estimacion['costo_por_proyecto']} {estimacion['moneda']}) "
            f"supera el presupuesto ({presupuestos['por_proyecto']} {estimacion['moneda']})"
        )
    if base is None:
        avisos.append("sin estimación de main para comparar (push a main o ejecución local sin --comparar)")
        return errores, avisos
    anterior = base["costo_por_proyecto"]
    alza = (estimacion["costo_por_proyecto"] - anterior) / anterior if anterior else 0.0
    estimacion["alza_vs_main"] = round(alza, 4)
    if alza > presupuestos["alza_maxima_vs_main"]:
        mensaje = f"el costo sube {alza:.0%} respecto de main (máximo {presupuestos['alza_maxima_vs_main']:.0%})"
        if ETIQUETA_APROBACION in etiquetas:
            avisos.append(mensaje + f"; aprobado con la etiqueta {ETIQUETA_APROBACION}")
        else:
            errores.append(mensaje + f"; necesita la etiqueta {ETIQUETA_APROBACION} (la pone I5)")
    return errores, avisos


def avisos_de_precios(precios: dict, hoy: date) -> list[str]:
    avisos = []
    for modelo in precios["modelos"]:
        dias = (hoy - date.fromisoformat(str(modelo["fecha_consulta"]))).days
        if dias > DIAS_PRECIO_VIGENTE:
            avisos.append(f"el precio de {modelo['modelo']} se consultó hace {dias} días; revisa la fuente")
    return avisos


def resumen(estimacion: dict, base: dict | None, errores: list[str], avisos: list[str]) -> str:
    moneda = estimacion["moneda"]
    lineas = [
        "### Estimación de costo del LLM (FinOps)",
        "",
        f"- Modelo: `{estimacion['modelo']}` · plantilla `{estimacion['plantilla_version']}` · k = {estimacion['rag_k']}",
        f"- Costo por proyecto: **{estimacion['costo_por_proyecto']} {moneda}** "
        f"(presupuesto {estimacion['presupuesto_por_proyecto']} {moneda})",
        f"- Costo mensual proyectado: {estimacion['costo_mensual']} {moneda}",
        f"- En main: {base['costo_por_proyecto']} {moneda}" if base else "- En main: sin estimación",
    ]
    if estimacion["ejemplo"]:
        lineas.append("- ⚠️ Calculado con contenido de ejemplo (`ejemplo: true`), no con precios reales.")
    lineas += [f"- Aviso: {a}" for a in avisos] + [f"- ❌ {e}" for e in errores]
    return "\n".join(lineas) + "\n"


SALIDA = ac.RAIZ / "finops" / "estimacion.json"
BASE = ac.RAIZ / "finops" / "base.json"  # estimación de main; el workflow la copia aquí


def main(argv: list[str] | None = None) -> int:
    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(encoding="utf-8")
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--comparar", action="store_true", help=f"compara con la estimación de main ({BASE.name})")
    parser.add_argument("--etiquetas", default=os.getenv("ETIQUETAS_PR", ""), help="etiquetas del PR, separadas por coma")
    parser.add_argument("--hoy", type=date.fromisoformat, default=date.today())
    args = parser.parse_args(argv)

    precios = ac.leer_yaml(ac.PRECIOS)
    presupuestos = ac.leer_yaml(ac.PRESUPUESTOS)
    estimacion = estimar(
        precios, presupuestos, ac.plantilla_de("redaccion_seccion"), ac.casos(),
        ac.fragmentos_peor_caso(presupuestos["rag_k"]),
    )
    if args.comparar and not BASE.exists():
        print(
            f"::error::No existe la estimación de main ({BASE}), así que el costo del PR no se puede "
            "comparar. Causa probable: falló el paso 'FinOps · estimación de main' o no copió su resultado "
            "a finops/base.json. Revisa ese paso del job calidad."
        )
        return 1
    base = ac.leer_json(BASE) if args.comparar else None
    etiquetas = {e.strip() for e in args.etiquetas.split(",") if e.strip()}
    errores, avisos = revisar(estimacion, presupuestos, base, etiquetas)
    avisos += avisos_de_precios(precios, args.hoy)

    SALIDA.parent.mkdir(parents=True, exist_ok=True)
    SALIDA.write_text(json.dumps(estimacion, ensure_ascii=False, indent=2), encoding="utf-8")
    texto = resumen(estimacion, base, errores, avisos)
    print(texto)
    if os.getenv("GITHUB_STEP_SUMMARY"):
        with open(os.environ["GITHUB_STEP_SUMMARY"], "a", encoding="utf-8") as archivo:
            archivo.write(texto)
    return 1 if errores else 0


if __name__ == "__main__":
    sys.exit(main())

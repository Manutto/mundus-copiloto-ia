"""Valida las plantillas de prompt de Asistente/plantillas/ (DAS, sección 5.2).

Para cada plantilla comprueba que tenga version, proposito y plantilla. La de redacción además debe:
- usar exactamente las variables que entrega el orquestador;
- incluir las 4 reglas de Mundus (información referencial, sin fuentes, solo datos entregados y
  sin cifras inventadas);
- llenarse con cada caso de eval/casos/ sin variables sobrantes ni faltantes;
- no superar el tope de tokens de entrada de eval/presupuestos.yaml con el peor caso de fragmentos.

Uso (desde la raíz del repo): python scripts/validar_plantillas.py
Devuelve 1 si encuentra errores.
"""

from __future__ import annotations

import sys

import agente_comun as ac

CAMPOS_OBLIGATORIOS = ("version", "proposito", "plantilla")


def validar_redaccion(nombre: str, plantilla: dict, presupuestos: dict) -> list[str]:
    errores = []
    texto = plantilla["plantilla"]
    variables = ac.variables_de(texto)
    if variables != ac.VARIABLES_REDACCION:
        errores.append(
            f"{nombre}: variables {sorted(variables)}; se esperaban {sorted(ac.VARIABLES_REDACCION)}"
        )
        return errores
    declaradas = set(plantilla.get("reglas") or [])
    if faltan := set(ac.REGLAS_MUNDUS) - declaradas:
        errores.append(f"{nombre}: faltan reglas de Mundus en 'reglas': {sorted(faltan)}")
    if ausentes := ac.reglas_ausentes(texto):
        errores.append(f"{nombre}: el texto no incluye las reglas de Mundus: {ausentes}")
    fragmentos = ac.fragmentos_peor_caso(presupuestos["rag_k"])
    for caso in ac.casos():
        errores += validar_con_caso(nombre, plantilla, caso, fragmentos, presupuestos)
    return errores


def validar_con_caso(nombre: str, plantilla: dict, caso: dict, fragmentos: list[str], presupuestos: dict) -> list[str]:
    """Llena la plantilla con un caso; llenar() ya falla si sobra o falta una variable."""
    try:
        prompts = ac.armar_prompts(caso["proyecto"], plantilla, fragmentos)
    except (KeyError, ValueError) as ex:
        return [f"{nombre}: no se pudo llenar con el caso {caso['id']}: {ex}"]
    tope = presupuestos["tokens_entrada_max_por_seccion"]
    return [
        f"{nombre}: la sección {p['codigo']} del caso {caso['id']} usa {tokens} tokens (tope {tope})"
        for p in prompts
        if (tokens := ac.estimar_tokens(p["texto"])) > tope
    ]


def validar() -> list[str]:
    presupuestos = ac.leer_yaml(ac.PRESUPUESTOS)
    todas = ac.plantillas()
    if not todas:
        return [f"no hay plantillas en {ac.PLANTILLAS}"]
    errores = []
    redaccion = 0
    for nombre, plantilla in todas.items():
        if not isinstance(plantilla, dict):
            errores.append(f"{nombre}: no es un mapa YAML")
            continue
        faltan = [c for c in CAMPOS_OBLIGATORIOS if not str(plantilla.get(c) or "").strip()]
        if faltan:
            errores.append(f"{nombre}: faltan campos {faltan}")
            continue
        if plantilla["proposito"] == "redaccion_seccion":
            redaccion += 1
            errores += validar_redaccion(nombre, plantilla, presupuestos)
        else:
            # Cada propósito nuevo (por ejemplo, el juez del nivel 2) agrega aquí su validación.
            errores.append(f"{nombre}: el propósito '{plantilla['proposito']}' no tiene validación definida")
    if redaccion != 1:
        errores.append(f"debe haber exactamente una plantilla de redacción; hay {redaccion}")
    return errores


def main() -> int:
    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(encoding="utf-8")
    errores = validar()
    if errores:
        print("\n".join(errores))
        print(f"{len(errores)} error(es) en las plantillas.")
        return 1
    print(f"OK: {len(ac.plantillas())} plantilla(s) válida(s).")
    return 0


if __name__ == "__main__":
    sys.exit(main())

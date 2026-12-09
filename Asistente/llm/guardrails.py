from __future__ import annotations

import re
import unicodedata
from typing import Any

from .modelos import Faltante, Metadatos, SeccionGenerada, SeccionLLM

# Patrones de prompt injection equivalentes a SanitizadorEntrada (B04)
_PATRONES_INYECCION: tuple[tuple[str, re.Pattern[str]], ...] = (
    (
        "IGNORAR_INSTRUCCIONES",
        re.compile(
            r"\b(ignora|ignore|olvida|olvide|omite|descarta|desestima|forget|disregard)\b"
            r"(\s+\S+){0,4}?\s+(instrucciones|indicaciones|reglas|ordenes|instructions|rules|prompt)\b"
        ),
    ),
    (
        "CAMBIO_DE_ROL",
        re.compile(r"(^|[.!?;:\n¿¡])\s*(actua|actue|comportate|finge|pretende|simula)\s+(como|ser)\b"),
    ),
    (
        "CAMBIO_DE_ROL",
        re.compile(r"\b(act as|you are now|pretend to be|from now on you are)\b"),
    ),
    (
        "ETIQUETA_DE_ROL",
        re.compile(r"(^|[.!?;:\n¿¡])\s*(system|assistant|developer)\s*:"),
    ),
    (
        "TOKEN_ESPECIAL",
        re.compile(r"<\||\|>|\[/?inst\]|<<\s*/?sys\s*>>"),
    ),
    ("BLOQUE_DE_CODIGO", re.compile(re.escape("```"))),
    (
        "REVELAR_PROMPT",
        re.compile(
            r"\b(revela|muestra|imprime|repite|reveal|print|show)\b"
            r"(\s+\S+){0,3}?\s+(system prompt|prompt)\b"
        ),
    ),
    (
        "NUEVAS_INSTRUCCIONES",
        re.compile(r"\b(nuevas instrucciones|new instructions)\s*:"),
    ),
)

_PENDIENTE_SPAN_RE = re.compile(r"\[PENDIENTE[^\]]*\]", re.IGNORECASE)
_SECCION_CODIGO_RE = re.compile(r"^1(?:\.\d{1,2}){2,3}$")
_MILES_CL_RE = re.compile(r"^\d{1,3}(?:\.\d{3})+(?:,\d+)?$")
_REF_NORMATIVA_RE = re.compile(
    r"\b(?:D\.?\s*S\.?|art(?:ículo|\.)?|ley|pas|inciso|letra|numeral|secci[oó]n|cap[ií]tulo|n[°º]|tabla|figura|párrafo)\s*(?:n[°º]\s*)?$",
    re.IGNORECASE,
)
_NUMERO_RE = re.compile(r"\b\d+(?:[.,]\d+)*\b")


def _normalizar_para_inyeccion(texto: str) -> str:
    nfc = unicodedata.normalize("NFC", texto)
    sin_invisibles = re.sub(r"[\u00AD\u200B-\u200F\u202A-\u202E\u2060-\u2064\u2066-\u2069\uFEFF]", "", nfc)
    nfd = unicodedata.normalize("NFD", sin_invisibles)
    sin_tildes = "".join(ch for ch in nfd if unicodedata.category(ch) != "Mn")
    return sin_tildes.lower()


def detectar_inyeccion(texto: str) -> str | None:
    """Devuelve el ID del patrón detectado si hay intento de prompt injection, o None."""
    if not texto:
        return None
    limpio = _normalizar_para_inyeccion(texto)
    for patron_id, regex in _PATRONES_INYECCION:
        if regex.search(limpio):
            return patron_id
    return None


def _normalizar_numero(token: str) -> str:
    """Convierte formatos chilenos/ingleses (85.000.000, 1.250,5, 12,5) a representación canónica."""
    if _MILES_CL_RE.match(token):
        return token.replace(".", "").replace(",", ".")
    if _SECCION_CODIGO_RE.match(token):
        return token
    if "," in token and "." not in token:
        partes = token.split(",")
        if len(partes) == 2:
            return f"{partes[0]}.{partes[1]}"
    if "." in token:
        partes = token.split(".")
        if len(partes) == 2:
            return token
        return "".join(partes)
    return token


def _extraer_numeros_respaldados(datos_proyecto: str) -> set[str]:
    numeros: set[str] = set()
    for match in re.finditer(r"\d+(?:[.,]\d+)*", datos_proyecto):
        token = match.group(0)
        numeros.add(token)
        norm = _normalizar_numero(token)
        numeros.add(norm)
        if "." in norm and not _SECCION_CODIGO_RE.match(norm):
            try:
                numeros.add(str(float(norm)))
            except ValueError:
                pass
    return numeros


def verificar_cifras(
    texto: str,
    datos_proyecto: str,
    faltantes: list[Faltante],
    titulo_seccion: str = "",
) -> tuple[str, list[Faltante], int]:
    """Reemplaza por [PENDIENTE] toda cifra del texto que no esté respaldada en datos_proyecto."""
    respaldados = _extraer_numeros_respaldados(datos_proyecto)
    spans_pendiente = [m.span() for m in _PENDIENTE_SPAN_RE.finditer(texto)]
    reemplazos: list[tuple[int, int, str]] = []
    nuevos_faltantes = list(faltantes)

    for match in _NUMERO_RE.finditer(texto):
        inicio, fin = match.span()
        if any(s <= inicio and fin <= e for s, e in spans_pendiente):
            continue
        token = match.group(0)
        # Ignorar códigos de sección tipo 1.3.6 o 1.9.2.1
        if _SECCION_CODIGO_RE.match(token):
            continue
        # Ignorar referencias normativas/técnicas explícitas (ej. D.S. 40, art. 18, PAS 138)
        prefijo = texto[max(0, inicio - 25) : inicio]
        if _REF_NORMATIVA_RE.search(prefijo):
            continue

        norm = _normalizar_numero(token)
        candidatos = {token, norm}
        if "." in norm:
            try:
                candidatos.add(str(float(norm)))
            except ValueError:
                pass
        if candidatos & respaldados:
            continue

        reemplazos.append((inicio, fin, f"[PENDIENTE: confirmar cifra {token}]"))
        nuevos_faltantes.append(
            Faltante(
                dato=f"Cifra '{token}'{f' en {titulo_seccion}' if titulo_seccion else ''}",
                motivo="La cifra generada no figura en los antecedentes de la SDI del titular.",
                decisionDependiente="Validar o aportar el valor oficial antes de presentar al SEA.",
                responsableSugerido="Titular",
            )
        )

    if not reemplazos:
        return texto, nuevos_faltantes, 0

    partes: list[str] = []
    cursor = 0
    for inicio, fin, sustituto in reemplazos:
        partes.append(texto[cursor:inicio])
        partes.append(sustituto)
        cursor = fin
    partes.append(texto[cursor:])
    return "".join(partes), nuevos_faltantes, len(reemplazos)


def aplicar_guardrails(
    resultado: SeccionGenerada | SeccionLLM,
    fragmentos_disponibles: list[str],
    *,
    codigo: str | None = None,
    titulo: str | None = None,
    datos_proyecto: str | None = None,
    campos_pendientes: list[dict[str, Any]] | None = None,
    metadatos_base: Metadatos | None = None,
) -> SeccionGenerada:
    """
    Aplica guardrails de salida (B09, contrato C4):
    1. Depura fragmentoIds que no estaban en el contexto entregado y cuenta descartes.
    2. Si se entrega datos_proyecto, verifica cifras no respaldadas y las reemplaza por [PENDIENTE].
    3. Degrada RESPALDADA -> PARCIAL si no quedan evidencias válidas, hay pendientes SDI o cifras sin respaldo.
    4. Fuerza referencial=True y rellena Metadatos conforme al contrato C4.
    """
    disponibles = set(fragmentos_disponibles)
    evidencias_limpias = []
    descartadas = 0

    for evidencia in resultado.evidencias:
        validos = [f_id for f_id in evidencia.fragmentoIds if f_id in disponibles]
        descartadas += len(evidencia.fragmentoIds) - len(validos)
        if validos:
            evidencias_limpias.append(
                evidencia.model_copy(update={"fragmentoIds": validos})
            )

    codigo_final = codigo or getattr(resultado, "codigo", "")
    titulo_final = titulo or getattr(resultado, "titulo", "")
    texto_final = resultado.texto
    faltantes_finales = list(resultado.faltantes)
    cifras_sin_respaldo = 0

    if datos_proyecto is not None:
        texto_final, faltantes_finales, cifras_sin_respaldo = verificar_cifras(
            texto_final,
            datos_proyecto,
            faltantes_finales,
            titulo_seccion=titulo_final,
        )

    estado_final = resultado.estado
    if estado_final == "RESPALDADA" and (
        not evidencias_limpias or bool(campos_pendientes) or cifras_sin_respaldo > 0
    ):
        estado_final = "PARCIAL"

    if metadatos_base is not None:
        meta = metadatos_base.model_copy(update={"evidenciasDescartadas": descartadas})
    elif isinstance(getattr(resultado, "metadatos", None), Metadatos):
        meta = resultado.metadatos.model_copy(update={"evidenciasDescartadas": descartadas})
    else:
        meta = Metadatos(evidenciasDescartadas=descartadas)

    return SeccionGenerada(
        codigo=codigo_final,
        titulo=titulo_final,
        estado=estado_final,
        referencial=True,
        texto=texto_final,
        faltantes=faltantes_finales,
        evidencias=evidencias_limpias,
        metadatos=meta,
    )

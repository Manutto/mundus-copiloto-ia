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

_PENDIENTE_SPAN_RE = re.compile(r"\[PENDIENTE\b\s*:?\s*([^\]]*)\]", re.IGNORECASE)
_PENDIENTE_INCOMPLETO_RE = re.compile(r"\[PENDIENTE\b[^\[\]\r\n]*(?=$|[\r\n\[])", re.IGNORECASE)
_SECCION_CODIGO_RE = re.compile(r"^1(?:\.\d{1,2}){2,3}$")
_MILES_CL_RE = re.compile(r"^\d{1,3}(?:\.\d{3})+(?:,\d+)?$")
_MILES_EN_RE = re.compile(r"^\d{1,3}(?:,\d{3})+(?:\.\d+)?$")
_LISTA_RE = re.compile(
    r"^[ \t]*(?:>[ \t]*)?(?:[-*+•◦▪‣–—−][ \t]+)?(?:\d+[.)][ \t]+|"
    r"(?:viñeta|parte|etapa|fase|paso|punto|actividad|tarea|[íi]tem|acci[oó]n|obra)[ \t]+\d+[ \t]*:)",
    re.MULTILINE | re.IGNORECASE,
)
_INICIO_ENCABEZADO_RE = re.compile(r"[ \t>#*_]*$")
_NUMERACION_ENCABEZADO_RE = re.compile(r"\d+(?:\.\d+)+\.[ \t]+")
_UNIDAD_RE = re.compile(r"^(?:ha|hect[aá]reas?|km|m[²³23]?|kV|kW|MW|USD|CLP|mes(?:es)?|d[ií]as?|a[nñ]os?)\b", re.IGNORECASE)
_REF_NORMATIVA_RE = re.compile(
    r"\b(?:D\.?\s*S\.?|art(?:ículo|\.)?|ley|pas|inciso|letra(?:\s+[a-z]\.)?|numeral|secci[oó]n|cap[ií]tulo|n[°º]|tabla|figura|párrafo)\s*(?:n[°º]\s*)?$",
    re.IGNORECASE,
)
_NUMERO_RE = re.compile(r"\b\d+(?:[.,]\d+)*\b")
_DATO_NUMERICO_RE = re.compile(r"^([^:\n]+):[ \t]*([+-]?\d+(?:[.,]\d+)*(?:[ \t]+[a-zA-ZáéíóúñÁÉÍÓÚÑ²³]+)?)\s*$", re.MULTILINE)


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


def _clave_dato(texto: str) -> str:
    sin_articulos = re.sub(r"\b(?:de|del|la|el)\b", "", _normalizar_para_inyeccion(texto))
    return " ".join(sin_articulos.strip().rstrip(".").split())


def _completar_dato(marca: re.Match[str], conocidos: dict[str, str]) -> str:
    valor = conocidos.get(_clave_dato(marca[1]))
    if valor is None:
        return marca[0]
    partes = valor.split()
    if len(partes) == 2 and re.match(rf"\s*{re.escape(partes[1])}\b", marca.string[marca.end():], re.IGNORECASE):
        return partes[0]
    return valor


def _normalizar_numero(token: str) -> str:
    """Convierte formatos chilenos/ingleses (85.000.000, 1.250,5, 12,5) a representación canónica."""
    if _MILES_CL_RE.match(token):
        return token.replace(".", "").replace(",", ".")
    if _MILES_EN_RE.fullmatch(token) and (token.count(",") > 1 or "." in token):
        return token.replace(",", "")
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
    codigo_seccion: str = "",
) -> tuple[str, list[Faltante], int]:
    """Reemplaza por [PENDIENTE] toda cifra del texto que no esté respaldada en datos_proyecto."""
    respaldados = _extraer_numeros_respaldados(datos_proyecto)
    spans_ignorados = [m.span() for patron in (_PENDIENTE_SPAN_RE, _LISTA_RE) for m in patron.finditer(texto)]
    reemplazos: list[tuple[int, int, str]] = []
    nuevos_faltantes = list(faltantes)

    for match in _NUMERO_RE.finditer(texto):
        inicio, fin = match.span()
        if any(s <= inicio and fin <= e for s, e in spans_ignorados):
            continue
        token = match.group(0)
        # Ignorar códigos de sección tipo 1.3.6 o 1.9.2.1
        if _SECCION_CODIGO_RE.match(token):
            continue
        inicio_linea = texto.rfind("\n", 0, inicio) + 1
        if codigo_seccion and _INICIO_ENCABEZADO_RE.fullmatch(texto[inicio_linea:inicio]):
            resto = texto[fin:].partition("\n")[0].lstrip(" .:)*_\t")
            es_titulo = token == codigo_seccion and bool(titulo_seccion) and (
                _normalizar_para_inyeccion(resto).startswith(_normalizar_para_inyeccion(titulo_seccion))
            )
            codigo_corto = codigo_seccion.removeprefix("1.")
            es_numeracion = (
                token.startswith((codigo_seccion + ".", codigo_corto + "."))
                or bool(_NUMERACION_ENCABEZADO_RE.match(texto[inicio:]))
            )
            es_subtitulo = es_numeracion and bool(resto) and not _UNIDAD_RE.match(resto)
            if es_titulo or es_subtitulo:
                continue
        # Ignorar referencias normativas/técnicas explícitas (ej. D.S. 40, art. 18, PAS 138)
        prefijo = texto[max(0, inicio - 25) : inicio]
        if _REF_NORMATIVA_RE.search(prefijo):
            continue

        norm = _normalizar_numero(token)
        candidatos = {token, norm}
        if _MILES_EN_RE.fullmatch(token):
            candidatos.add(token.replace(",", ""))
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
    texto_final = _PENDIENTE_INCOMPLETO_RE.sub(lambda marca: marca[0].rstrip() + "]", resultado.texto)
    faltantes_finales = list(resultado.faltantes)
    if datos_proyecto:
        conocidos = {_clave_dato(m[1]): m[2] for m in _DATO_NUMERICO_RE.finditer(datos_proyecto)}
        texto_final = _PENDIENTE_SPAN_RE.sub(lambda marca: _completar_dato(marca, conocidos), texto_final)
        faltantes_finales = [f for f in faltantes_finales if _clave_dato(f.dato) not in conocidos]
    registrados = {_normalizar_para_inyeccion(f.dato.strip().rstrip(".")) for f in faltantes_finales}
    for marca in _PENDIENTE_SPAN_RE.finditer(texto_final):
        dato = (marca.group(1) or titulo_final).strip().rstrip(".")
        clave = _normalizar_para_inyeccion(dato)
        if clave and clave not in registrados:
            registrados.add(clave)
            faltantes_finales.append(Faltante(
                dato=dato,
                motivo="Pendiente indicado en el borrador.",
                decisionDependiente="",
                responsableSugerido="",
            ))
    cifras_sin_respaldo = 0

    if datos_proyecto is not None:
        texto_final, faltantes_finales, cifras_sin_respaldo = verificar_cifras(
            texto_final,
            datos_proyecto,
            faltantes_finales,
            titulo_seccion=titulo_final,
            codigo_seccion=codigo_final,
        )

    estado_final = resultado.estado
    if estado_final == "RESPALDADA" and (
        not evidencias_limpias or bool(campos_pendientes) or faltantes_finales or cifras_sin_respaldo > 0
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

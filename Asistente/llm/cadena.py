from __future__ import annotations

import os
import time
from typing import Any

from .guardrails import aplicar_guardrails, detectar_inyeccion
from .modelos import Metadatos, SeccionGenerada, SeccionLLM
from .prompts import SYSTEM_PROMPT, formatear_prompt_redaccion
from .proveedores import (
    ProveedorFake,
    obtener_configuracion_llm,
    obtener_llm_principal,
    obtener_llm_respaldo,
    obtener_modo_proveedor,
)


class EntradaRechazadaError(ValueError):
    """Se lanza cuando una entrada contiene un patrón de prompt injection."""

    def __init__(self, campo: str, patron: str):
        self.campo = campo
        self.patron = patron
        super().__init__(f"Entrada rechazada en '{campo}' por patrón {patron}.")


def crear_cadena_redaccion(proveedor: str | None = None):
    """
    Crea la cadena LCEL (prompt | llm_estructurado) para proveedores reales (cloud / ollama).
    Cuando proveedor == 'fake', devuelve ProveedorFake sin requerir claves ni red.
    """
    modo = proveedor or obtener_modo_proveedor()
    if modo == "fake":
        return ProveedorFake()

    from langchain_core.prompts import ChatPromptTemplate

    if modo == "ollama":
        llm_con_respaldo = obtener_llm_respaldo()
    else:
        try:
            principal = obtener_llm_principal()
        except Exception:
            principal = None
        respaldo = obtener_llm_respaldo()
        llm_con_respaldo = principal.with_fallbacks([respaldo]) if principal else respaldo

    llm_estructurado = llm_con_respaldo.with_structured_output(SeccionLLM, include_raw=True)
    prompt = ChatPromptTemplate.from_messages(
        [
            ("system", SYSTEM_PROMPT),
            ("human", "{prompt_usuario}"),
        ]
    )
    return prompt | llm_estructurado


def _extraer_tokens_y_modelo(raw: Any, modelo_defecto: str) -> tuple[int, int, str, bool]:
    if raw is None:
        return 0, 0, modelo_defecto, False
    uso = getattr(raw, "usage_metadata", None) or {}
    meta_resp = getattr(raw, "response_metadata", None) or {}
    tokens_in = int(uso.get("input_tokens") or 0)
    tokens_out = int(uso.get("output_tokens") or 0)
    modelo_real = str(meta_resp.get("model") or meta_resp.get("model_name") or modelo_defecto)
    uso_respaldo = "qwen" in modelo_real.lower() or "ollama" in str(meta_resp).lower()
    return tokens_in, tokens_out, modelo_real, uso_respaldo


def _invocar_con_reintentos(cadena: Any, payload: dict[str, Any]):
    from tenacity import retry, stop_after_attempt, wait_exponential

    @retry(stop=stop_after_attempt(2), wait=wait_exponential(min=1, max=4), reraise=True)
    def _llamar():
        return cadena.invoke(payload)

    return _llamar()


def _extraer_fragmento_ids(fragmentos: list[dict[str, Any] | str]) -> list[str]:
    ids: list[str] = []
    for frag in fragmentos:
        if isinstance(frag, dict):
            fid = frag.get("fragmentoId") or frag.get("id")
            if fid:
                ids.append(str(fid))
        elif isinstance(frag, str) and frag.strip():
            # Compatibilidad con el formato anterior "- ID: <id>: <texto>" o "<id>: <texto>"
            limpio = frag.strip().removeprefix("- ID:").strip()
            ids.append(limpio.split(":", 1)[0].strip())
    return ids


def redactar_seccion(
    *,
    codigo: str,
    titulo: str,
    tipo_ingreso: str = "DIA",
    proyecto: str = "",
    datos_sdi: str = "",
    fragmentos: list[dict[str, Any] | str] | None = None,
    campos_pendientes: list[dict[str, Any]] | None = None,
    proveedor: str | None = None,
) -> SeccionGenerada:
    """Orquesta la redacción de una sección: valida entrada, arma prompt YAML, llama LLM y aplica guardrails."""
    for nombre_campo, contenido in (
        ("codigo", codigo),
        ("titulo", titulo),
        ("proyecto", proyecto),
        ("datos_sdi", datos_sdi),
    ):
        if patron := detectar_inyeccion(contenido):
            raise EntradaRechazadaError(nombre_campo, patron)

    lista_fragmentos = fragmentos or []
    pendientes = ", ".join(c.get("etiqueta") or c["codigo"] for c in (campos_pendientes or []))
    datos_prompt = f"{datos_sdi}\nCampos pendientes de la SDI: {pendientes}" if pendientes else datos_sdi
    prompt_usuario = formatear_prompt_redaccion(
        codigo=codigo,
        titulo=titulo,
        tipo_ingreso=tipo_ingreso,
        proyecto=proyecto or f"Sección {codigo} - {titulo}",
        datos_sdi=datos_prompt,
        fragmentos=lista_fragmentos,
    )
    fragmento_ids = _extraer_fragmento_ids(lista_fragmentos)
    datos_respaldo = "\n".join(p for p in (proyecto, datos_sdi) if p)

    modo = proveedor or obtener_modo_proveedor()
    config = obtener_configuracion_llm({**os.environ, "LLM_PROVEEDOR": modo})
    inicio = time.perf_counter()

    if modo == "fake":
        fake = ProveedorFake()
        seccion_llm, uso = fake.redactar(
            codigo=codigo,
            titulo=titulo,
            datos_sdi=datos_sdi,
            fragmento_ids=fragmento_ids,
            campos_pendientes=campos_pendientes,
            prompt_texto=prompt_usuario,
        )
        tokens_in = uso["tokens_entrada"]
        tokens_out = uso["tokens_salida"]
        modelo_usado = fake.modelo
        uso_respaldo = False
    else:
        cadena = crear_cadena_redaccion(modo)
        resultado_bruto = _invocar_con_reintentos(cadena, {"prompt_usuario": prompt_usuario})
        if isinstance(resultado_bruto, dict) and "parsed" in resultado_bruto:
            seccion_llm = resultado_bruto["parsed"]
            raw = resultado_bruto.get("raw")
            tokens_in, tokens_out, modelo_usado, uso_respaldo = _extraer_tokens_y_modelo(
                raw, config["modelo"]
            )
            if modo == "ollama":
                uso_respaldo = True
            if seccion_llm is None:
                segundo = _invocar_con_reintentos(cadena, {"prompt_usuario": prompt_usuario})
                seccion_llm = segundo["parsed"]
                entrada, salida, _, _ = _extraer_tokens_y_modelo(segundo.get("raw"), config["modelo"])
                tokens_in += entrada
                tokens_out += salida
                if seccion_llm is None:
                    modelo_usado = "error"
                    seccion_llm = SeccionLLM(
                        estado="SIN_INFORMACION",
                        texto="[PENDIENTE: no se pudo generar esta sección]",
                    )
        else:
            seccion_llm = resultado_bruto
            tokens_in, tokens_out, modelo_usado, uso_respaldo = 0, 0, config["modelo"], modo == "ollama"

    latencia_ms = int((time.perf_counter() - inicio) * 1000)
    metadatos_base = Metadatos(
        modelo=modelo_usado,
        usoRespaldo=uso_respaldo,
        tokensEntrada=tokens_in,
        tokensSalida=tokens_out,
        latenciaMs=latencia_ms,
        evidenciasDescartadas=0,
    )
    return aplicar_guardrails(
        seccion_llm,
        fragmento_ids,
        codigo=codigo,
        titulo=titulo,
        datos_proyecto=datos_respaldo,
        campos_pendientes=campos_pendientes,
        metadatos_base=metadatos_base,
    )

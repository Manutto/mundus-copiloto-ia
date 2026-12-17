from __future__ import annotations

import os
from typing import Any

from .modelos import Evidencia, Faltante, SeccionLLM

PROVEEDORES_VALIDOS = ("cloud", "ollama", "fake")
MODELO_PRINCIPAL_DEFECTO = "claude-3-5-sonnet-20241022"
MODELO_RESPALDO_DEFECTO = "qwen2.5:7b"
MODELO_FAKE_NOMBRE = "fake-mundus-v1"


def obtener_modo_proveedor(env: dict[str, str] | None = None) -> str:
    """Obtiene LLM_PROVEEDOR (cloud | ollama | fake); por defecto 'fake' en local/CI sin claves."""
    fuente = env if env is not None else os.environ
    valor = (fuente.get("LLM_PROVEEDOR") or "fake").strip().lower()
    if valor not in PROVEEDORES_VALIDOS:
        raise ValueError(
            f"LLM_PROVEEDOR inválido: {valor!r}. Valores permitidos: {', '.join(PROVEEDORES_VALIDOS)}"
        )
    return valor


def obtener_configuracion_llm(env: dict[str, str] | None = None) -> dict[str, str]:
    """Devuelve la configuración activa del LLM para metadatos y /version."""
    fuente = env if env is not None else os.environ
    modo = obtener_modo_proveedor(fuente)
    modelo_principal = fuente.get("LLM_MODELO") or fuente.get("LLM_PRINCIPAL") or MODELO_PRINCIPAL_DEFECTO
    modelo_respaldo = fuente.get("LLM_RESPALDO") or MODELO_RESPALDO_DEFECTO
    if modo == "fake":
        modelo_activo = MODELO_FAKE_NOMBRE
    elif modo == "ollama":
        modelo_activo = modelo_respaldo
    else:
        modelo_activo = modelo_principal
    return {
        "proveedor": modo,
        "modelo": modelo_activo,
        "modeloPrincipal": modelo_principal,
        "modeloRespaldo": modelo_respaldo,
    }


class ProveedorFake:
    """Proveedor determinista para pruebas unitarias, CI nivel 1 y desarrollo sin API key."""

    def __init__(self, nombre_modelo: str = MODELO_FAKE_NOMBRE):
        self.modelo = nombre_modelo

    def redactar(
        self,
        *,
        codigo: str,
        titulo: str,
        datos_sdi: str,
        fragmento_ids: list[str],
        campos_pendientes: list[dict[str, Any]] | None = None,
        prompt_texto: str = "",
    ) -> tuple[SeccionLLM, dict[str, int]]:
        pendientes = campos_pendientes or []
        tiene_datos = bool(
            datos_sdi.strip()
            and "La SDI no tiene campos" not in datos_sdi
            and "sin información" not in datos_sdi.lower()
        )
        tiene_evidencias = bool(fragmento_ids)

        faltantes: list[Faltante] = [
            Faltante(
                dato=str(c.get("etiqueta") or c.get("codigo") or "Dato SDI"),
                motivo="Informado como pendiente en la SDI del titular.",
                decisionDependiente=f"Completar sección {codigo} ({titulo}).",
                responsableSugerido=str(c.get("responsable") or "Titular"),
            )
            for c in pendientes
        ]

        if not tiene_datos and not tiene_evidencias:
            estado = "SIN_INFORMACION"
            texto = f"Para la sección {titulo} se requiere [PENDIENTE: antecedentes técnicos del titular]."
            if not faltantes:
                faltantes.append(
                    Faltante(
                        dato=f"Antecedentes de {titulo}",
                        motivo="No se entregaron datos disponibles ni fragmentos de respaldo.",
                        decisionDependiente=f"Redacción completa de la sección {codigo}.",
                        responsableSugerido="Titular",
                    )
                )
        elif not tiene_datos or pendientes:
            estado = "PARCIAL"
            texto = (
                f"Borrador referencial de la sección {titulo} elaborado con los antecedentes "
                "entregados por el titular. Se mantiene [PENDIENTE: completar antecedentes faltantes]."
            )
        else:
            estado = "RESPALDADA"
            texto = (
                f"Borrador referencial de la sección {titulo} elaborado conforme a los "
                "antecedentes entregados en la SDI del proyecto."
            )

        evidencias = (
            [Evidencia(parrafo=1, fragmentoIds=[fragmento_ids[0]])] if fragmento_ids else []
        )
        tokens_entrada = max(1, len(prompt_texto) // 3) if prompt_texto else 150
        tokens_salida = max(1, len(texto) // 3)
        salida = SeccionLLM(
            estado=estado,
            texto=texto,
            faltantes=faltantes,
            evidencias=evidencias,
        )
        return salida, {
            "tokens_entrada": tokens_entrada,
            "tokens_salida": tokens_salida,
        }


def obtener_llm_principal():
    """Configura el modelo LLM principal en la nube según las variables de entorno."""
    from langchain_anthropic import ChatAnthropic

    api_key = os.getenv("ANTHROPIC_API_KEY", "").strip()
    if not api_key:
        raise RuntimeError("Falta la variable de entorno ANTHROPIC_API_KEY para el proveedor cloud.")
    modelo_nombre = os.getenv("LLM_MODELO") or os.getenv("LLM_PRINCIPAL") or MODELO_PRINCIPAL_DEFECTO
    return ChatAnthropic(model=modelo_nombre, temperature=0.2, max_tokens=1500, timeout=60)


def obtener_llm_respaldo():
    """Configura el modelo local de respaldo en Ollama."""
    from langchain_ollama import ChatOllama

    modelo_local = os.getenv("LLM_RESPALDO", MODELO_RESPALDO_DEFECTO)
    base_url = os.getenv("OLLAMA_URL", "http://localhost:11434")
    # Ollama usa por defecto un contexto corto: el prompt con fragmentos del RAG no cabría.
    num_ctx = int(os.getenv("OLLAMA_NUM_CTX", "8192"))
    return ChatOllama(model=modelo_local, base_url=base_url, temperature=0.2, num_ctx=num_ctx)

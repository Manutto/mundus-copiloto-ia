"""Contexto RAG para redactar una sección cuando el orquestador no envía fragmentos.

El backend (AsistenteHttp) llama a /llm/redactar-seccion con `fragmentos: []`. Para que el
pre-informe use las guías del SEA y las DdP de igual tipología, el Asistente los recupera aquí
con la búsqueda filtrada de B07. Si la base vectorial no responde, la sección se redacta sin
fragmentos (el guardrail la deja PARCIAL o SIN_INFORMACION) en vez de fallar.
"""

from __future__ import annotations

import logging
import os
from typing import Any, Callable

log = logging.getLogger(__name__)

LARGO_MAXIMO_TEXTO = 1200


def _entero(nombre: str, defecto: int) -> int:
    try:
        return max(0, min(20, int(os.getenv(nombre, str(defecto)))))
    except ValueError:
        return defecto


def rag_en_redaccion_activo() -> bool:
    return os.getenv("RAG_EN_REDACCION", "true").strip().lower() == "true"


def recuperar_para_seccion(
    *,
    codigo: str,
    titulo: str,
    proyecto: str = "",
    buscador: Callable[..., list[dict[str, Any]]] | None = None,
) -> list[dict[str, Any]]:
    """Fragmentos C3 para la sección: guías por similitud y DdP filtradas por la misma sección."""
    if not rag_en_redaccion_activo():
        return []
    consulta = f"{titulo}. {proyecto}".strip(" .")
    if len(consulta) < 3:
        return []
    try:
        if buscador is None:
            from rag.recuperar import buscar_filtrado as buscador
        fragmentos = buscador(
            consulta,
            seccion_ddp=codigo,
            k_guia=_entero("RAG_K_GUIA", 3),
            k_ddp=_entero("RAG_K_DDP", 3),
        )
    except Exception as ex:  # la base vectorial es opcional para redactar
        log.warning("RAG no disponible para la sección %s: %s", codigo, ex)
        return []
    return [
        {
            "fragmentoId": str(f["fragmentoId"]),
            "titulo": f.get("titulo"),
            "pagina": f.get("pagina"),
            "texto": str(f.get("texto") or "")[:LARGO_MAXIMO_TEXTO],
        }
        for f in fragmentos
        if f.get("fragmentoId")
    ]

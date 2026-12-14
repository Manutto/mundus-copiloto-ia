from __future__ import annotations

from contextlib import asynccontextmanager
import json
import os
from pathlib import Path
from typing import Any, List, Optional

from fastapi import FastAPI, HTTPException
from pydantic import BaseModel, Field

from llm.cadena import EntradaRechazadaError, redactar_seccion
from llm.modelos import SeccionGenerada
from llm.proveedores import obtener_configuracion_llm

MANIFIESTO_RUTA = Path(__file__).resolve().parents[1] / "agente.json"


@asynccontextmanager
async def lifespan(app: FastAPI):
    # Evita exigir variables de PostgreSQL al levantar solo el módulo LLM o en pruebas unitarias.
    if os.getenv("PRECARGAR_EMBEDDINGS", "false").lower() == "true":
        from rag.buscar import obtener_modelo

        obtener_modelo()
    yield


app = FastAPI(
    title="TAVI - API Asistente RAG SEIA",
    version="0.1.0",
    lifespan=lifespan,
)


class CampoPendienteInput(BaseModel):
    codigo: str
    etiqueta: Optional[str] = None
    responsable: Optional[str] = "Titular"
    fechaEntrega: Optional[str] = None


class SolicitudRedaccion(BaseModel):
    codigo: str = Field(..., min_length=1, description="Código de la sección DdP, ej: 1.3.6")
    titulo: str = Field(..., min_length=1, description="Título de la sección")
    tipoIngreso: str = Field(default="DIA", description="DIA o EIA")
    proyecto: str = Field(default="", description="Resumen del encabezado del proyecto")
    datosSdi: str = Field(default="", description="Campos SDI de la sección")
    fragmentos: List[dict[str, Any] | str] = Field(
        default_factory=list,
        description="Fragmentos C3 o textos con su ID para trazabilidad",
    )
    camposPendientes: List[CampoPendienteInput] = Field(default_factory=list)


class SolicitudSeccionLegacy(BaseModel):
    """Compatibilidad con payload previo de /api/v1/generar-seccion."""

    codigo_seccion: str
    titulo_seccion: str
    datos_proyecto: str
    contexto_rag: List[str]


class ConsultaBusqueda(BaseModel):
    consulta: str = Field(..., min_length=3, description="Texto o pregunta a buscar en el corpus SEIA")
    top_k: int = Field(5, ge=1, le=20)
    fuente_tipo: str | None = Field(
        None,
        description="Filtro opcional de fuente, por ejemplo GUIA o DDP",
    )
    tipologia: str | None = None
    seccion_ddp: str | None = None


@app.get("/health")
@app.get("/salud")
def health():
    return {"status": "ok"}


@app.get("/version")
def version():
    if MANIFIESTO_RUTA.is_file():
        return json.loads(MANIFIESTO_RUTA.read_text(encoding="utf-8"))
    return {
        "version": "desarrollo",
        "llm": obtener_configuracion_llm(),
    }


@app.post("/llm/redactar-seccion", response_model=SeccionGenerada)
def endpoint_redactar_seccion(solicitud: SolicitudRedaccion):
    try:
        return redactar_seccion(
            codigo=solicitud.codigo,
            titulo=solicitud.titulo,
            tipo_ingreso=solicitud.tipoIngreso,
            proyecto=solicitud.proyecto,
            datos_sdi=solicitud.datosSdi,
            fragmentos=solicitud.fragmentos,
            campos_pendientes=[c.model_dump() for c in solicitud.camposPendientes],
        )
    except EntradaRechazadaError as ex:
        raise HTTPException(status_code=422, detail=str(ex)) from ex
    except Exception as ex:
        raise HTTPException(status_code=500, detail=f"Error en la generación del LLM: {ex}") from ex


@app.post("/api/v1/generar-seccion", response_model=SeccionGenerada)
def generar_seccion_legacy(solicitud: SolicitudSeccionLegacy):
    try:
        return redactar_seccion(
            codigo=solicitud.codigo_seccion,
            titulo=solicitud.titulo_seccion,
            datos_sdi=solicitud.datos_proyecto,
            fragmentos=solicitud.contexto_rag,
        )
    except EntradaRechazadaError as ex:
        raise HTTPException(status_code=422, detail=str(ex)) from ex
    except Exception as ex:
        raise HTTPException(status_code=500, detail=f"Error en la generación del LLM: {ex}") from ex


@app.post("/rag/buscar")
def endpoint_buscar(body: ConsultaBusqueda):
    try:
        from rag.buscar import buscar_hibrido

        resultados = buscar_hibrido(
            consulta=body.consulta,
            top_k=body.top_k,
            fuente_tipo=body.fuente_tipo,
            tipologia=body.tipologia,
            seccion_ddp=body.seccion_ddp,
        )
        return {
            "consulta": body.consulta,
            "total": len(resultados),
            "resultados": resultados,
        }
    except Exception as ex:
        raise HTTPException(status_code=500, detail=str(ex)) from ex

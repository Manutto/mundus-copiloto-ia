from __future__ import annotations

from contextlib import asynccontextmanager
import json
import logging
import os
from pathlib import Path
from typing import Any, List, Optional

from fastapi import FastAPI, HTTPException
from pydantic import BaseModel, Field
from psycopg import Error as ErrorPostgres

from llm.cadena import EntradaRechazadaError, redactar_seccion
from llm.modelos import SeccionGenerada
from llm.proveedores import obtener_configuracion_llm
from rag.router import router as rag_router
from rag.recuperar import buscar_comparables, texto_referencial
from llm.revision_preinforme import fragmentos_revision, revisiones

MANIFIESTO_RUTA = Path(__file__).resolve().parents[1] / "agente.json"
logger = logging.getLogger("uvicorn.error")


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


app.include_router(rag_router)


class CampoPendienteInput(BaseModel):
    codigo: str
    etiqueta: Optional[str] = None
    responsable: Optional[str] = "Titular"
    fechaEntrega: Optional[str] = None


class BusquedaComparableInput(BaseModel):
    consulta: str = Field(min_length=3)
    nombreProyecto: str
    tipologia: str
    descripcionTipologia: str = ""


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
    comparables: BusquedaComparableInput | None = None


class SolicitudSeccionLegacy(BaseModel):
    """Compatibilidad con payload previo de /api/v1/generar-seccion."""

    codigo_seccion: str
    titulo_seccion: str
    datos_proyecto: str
    contexto_rag: List[str]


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
        fragmentos = solicitud.fragmentos
        usa_comparables = solicitud.codigo == "1.10" or solicitud.codigo.startswith(("1.6.", "1.7.", "1.8.", "1.9."))
        if solicitud.comparables is not None and not fragmentos and usa_comparables:
            busqueda = solicitud.comparables
            try:
                recuperados = buscar_comparables(
                    busqueda.consulta, seccion=solicitud.codigo, tipologia=busqueda.tipologia,
                    descripcion_tipologia=busqueda.descripcionTipologia, nombre_proyecto=busqueda.nombreProyecto,
                )
                referencias = []
                for f in recuperados:
                    texto = texto_referencial(f["texto"])
                    if texto:
                        fragmentos.append({"fragmentoId": f["fragmentoId"], "titulo": "DdP comparable", "texto": texto})
                        referencias.append((f["expedienteId"], f["pagina"]))
                logger.info("DdP comparables sección=%s tipología=%s referencias=%s",
                            solicitud.codigo, busqueda.tipologia, referencias)
            except (ErrorPostgres, OSError, RuntimeError, ValueError) as ex:
                logger.warning("No se pudo recuperar DdP comparables para %s: %s",
                               solicitud.codigo, type(ex).__name__)
        alertas = []
        if solicitud.comparables is not None and os.getenv("REVISION_PREINFORME", "true").lower() == "true":
            busqueda = solicitud.comparables
            alertas = revisiones(solicitud.codigo, solicitud.tipoIngreso, busqueda.tipologia, busqueda.descripcionTipologia)
        resultado = redactar_seccion(
            codigo=solicitud.codigo,
            titulo=solicitud.titulo,
            tipo_ingreso=solicitud.tipoIngreso,
            proyecto=solicitud.proyecto,
            datos_sdi=solicitud.datosSdi,
            fragmentos=fragmentos + fragmentos_revision(alertas),
            campos_pendientes=[c.model_dump() for c in solicitud.camposPendientes],
        )
        resultado.faltantes = alertas + [
            f.model_copy(update={"fuentes": []}) for f in resultado.faltantes
        ]
        return resultado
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

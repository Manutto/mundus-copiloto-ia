from contextlib import asynccontextmanager
from fastapi import FastAPI, HTTPException
from pydantic import BaseModel, Field

from rag.buscar import buscar_hibrido, obtener_modelo

# Importar componentes de tu módulo llm
from llm.cadena import crear_cadena_redaccion
from llm.guardrails import aplicar_guardrails
from llm.modelos import SeccionGenerada
import time
from typing import List, Optional

# Estructura del payload que enviará el backend Java
class SolicitudSeccion(BaseModel):
    codigo_seccion: str
    titulo_seccion: str
    datos_proyecto: str
    contexto_rag: List[str]  # Lista de fragmentos de referencia con sus IDs

@app.post("/api/v1/generar-seccion", response_model=SeccionGenerada)
async def generar_seccion(solicitud: SolicitudSeccion):
    try:
        inicio = time.time()
        
        # 1. Obtener la cadena de redacción (con fallback Cloud -> Ollama)
        cadena = crear_cadena_redaccion()
        
        # 2. Preparar los inputs para el Prompt
        contexto_texto = "\n".join([f"- ID: {f}" for f in solicitud.contexto_rag])
        
        input_datos = {
            "codigo_seccion": solicitud.codigo_seccion,
            "titulo_seccion": solicitud.titulo_seccion,
            "datos_proyecto": solicitud.datos_proyecto,
            "contexto_rag": contexto_texto
        }
        
        # 3. Invocar al LLM a través de LangChain
        resultado_bruto = cadena.invoke(input_datos)
        
        if isinstance(resultado_bruto, dict) and "parsed" in resultado_bruto:
            seccion_generada = resultado_bruto["parsed"]
        else:
            seccion_generada = resultado_bruto

        # 4. Aplicar los Guardrails de trazabilidad y evidencias
        fragmentos_ids = [f.split(":")[0].replace("- ID:", "").strip() for f in solicitud.contexto_rag]
        seccion_validada = aplicar_guardrails(seccion_generada, fragmentos_ids)
        
        # 5. Calcular metadatos de latencia y agregarlos
        latencia = round(time.time() - inicio, 2)
        if seccion_validada.metadatos is None:
            seccion_validada.metadatos = {}
        seccion_validada.metadatos["latencia_segundos"] = latencia

        return seccion_validada

    except Exception as e:
        raise HTTPException(status_code=500, detail=f"Error en la generación del LLM: {str(e)}")


@asynccontextmanager
async def lifespan(app: FastAPI):
    obtener_modelo()
    yield


app = FastAPI(
    title="TAVI - API Asistente RAG SEIA",
    version="0.1.0",
    lifespan=lifespan,
)


class ConsultaBusqueda(BaseModel):
    consulta: str = Field(..., min_length=3, description="Texto o pregunta a buscar en el corpus SEIA")
    top_k: int = Field(5, ge=1, le=20)
    fuente_tipo: str | None = Field(
        None,
        description="Filtro opcional: GUIA, ICE, RCA, ANTECEDENTE, CRITERIO, DIA, ADENDA, PAS, NORMATIVA",
    )


@app.get("/health")
def health():
    return {"status": "ok"}


@app.post("/rag/buscar")
def endpoint_buscar(body: ConsultaBusqueda):
    try:
        resultados = buscar_hibrido(
            consulta=body.consulta,
            top_k=body.top_k,
            fuente_tipo=body.fuente_tipo,
        )
        return {
            "consulta": body.consulta,
            "total": len(resultados),
            "resultados": resultados,
        }
    except Exception as e:
        raise HTTPException(status_code=500, detail=str(e))
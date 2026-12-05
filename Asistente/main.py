from contextlib import asynccontextmanager
from fastapi import FastAPI, HTTPException
from pydantic import BaseModel, Field

from rag.buscar import buscar_hibrido, obtener_modelo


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
        description="Filtro opcional de fuente, por ejemplo GUIA o DDP",
    )
    tipologia: str | None = None
    seccion_ddp: str | None = None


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
            tipologia=body.tipologia,
            seccion_ddp=body.seccion_ddp,
        )
        return {
            "consulta": body.consulta,
            "total": len(resultados),
            "resultados": resultados,
        }
    except Exception as e:
        raise HTTPException(status_code=500, detail=str(e))

from contextlib import asynccontextmanager
from fastapi import FastAPI

from rag.buscar import obtener_modelo
from rag.router import router as rag_router


@asynccontextmanager
async def lifespan(app: FastAPI):
    obtener_modelo()
    yield


app = FastAPI(
    title="TAVI - API Asistente RAG SEIA",
    version="0.1.0",
    lifespan=lifespan,
)


app.include_router(rag_router)

@app.get("/health")
def health():
    return {"status": "ok"}

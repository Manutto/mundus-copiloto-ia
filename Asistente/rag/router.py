from typing import Literal

from fastapi import APIRouter
from pydantic import BaseModel, ConfigDict, Field

from rag import buscar, recuperar

router = APIRouter(prefix="/rag", tags=["RAG"])
FuenteC3 = Literal["GUIA", "CRITERIO", "PAS", "DDP"]


class FiltrosBusqueda(BaseModel):
    model_config = ConfigDict(extra="forbid", str_strip_whitespace=True)
    tipologia: str | None = Field(None, min_length=1)
    seccionDdp: str | None = Field(None, min_length=1)
    fuentes: list[FuenteC3] | None = None


class ConsultaBusquedaC3(BaseModel):
    model_config = ConfigDict(extra="forbid", str_strip_whitespace=True)
    consulta: str = Field(min_length=3)
    filtros: FiltrosBusqueda = Field(default_factory=FiltrosBusqueda)
    kGuia: int = Field(4, ge=0, le=20)
    kDdp: int = Field(4, ge=0, le=20)


class ConsultaBusquedaLegacy(BaseModel):
    model_config = ConfigDict(extra="forbid", str_strip_whitespace=True)
    consulta: str = Field(min_length=3)
    top_k: int = Field(5, ge=1, le=20)
    fuente_tipo: str | None = None
    tipologia: str | None = None
    seccion_ddp: str | None = None


class FragmentoC3(BaseModel):
    fragmentoId: str
    fuenteTipo: FuenteC3
    documentoId: int | None
    expedienteId: str | None
    titulo: str | None
    seccionDdp: str | None
    pagina: int | None
    texto: str
    similitud: float


@router.post("/buscar", response_model=list[FragmentoC3] | dict)
def endpoint_buscar(body: ConsultaBusquedaC3 | ConsultaBusquedaLegacy):
    if isinstance(body, ConsultaBusquedaLegacy):
        resultados = buscar.buscar_hibrido(
            body.consulta,
            top_k=body.top_k,
            fuente_tipo=body.fuente_tipo,
            tipologia=body.tipologia,
            seccion_ddp=body.seccion_ddp,
        )
        return {"consulta": body.consulta, "total": len(resultados), "resultados": resultados}
    return recuperar.buscar_filtrado(
        body.consulta, tipologia=body.filtros.tipologia,
        seccion_ddp=body.filtros.seccionDdp, fuentes=body.filtros.fuentes,
        k_guia=body.kGuia, k_ddp=body.kDdp,
    )


class SolicitudEmbedding(BaseModel):
    model_config = ConfigDict(extra="forbid", str_strip_whitespace=True)
    texto: str = Field(min_length=1)
    tipo: Literal["passage", "query"] = "passage"


class RespuestaEmbedding(BaseModel):
    modelo: str
    dimensiones: int
    embedding: list[float]


@router.post("/embeber", response_model=RespuestaEmbedding)
def endpoint_embeber(body: SolicitudEmbedding):
    vector = buscar.obtener_modelo().encode(
        f"{body.tipo}: {body.texto}", normalize_embeddings=True
    ).tolist()
    return {"modelo": buscar.MODELO_NOMBRE, "dimensiones": len(vector), "embedding": vector}

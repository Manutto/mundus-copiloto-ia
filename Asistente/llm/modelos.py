from typing import List, Literal
from pydantic import BaseModel, Field

EstadoSeccion = Literal["RESPALDADA", "PARCIAL", "SIN_INFORMACION"]


class FuenteRevision(BaseModel):
    tipo: str
    titulo: str
    url: str


class Faltante(BaseModel):
    dato: str = Field(description="Dato o información que falta en la SDI")
    motivo: str = Field(description="Por qué el SEA exige este dato")
    decisionDependiente: str = Field(description="Qué decisión técnica depende de este dato")
    responsableSugerido: str = Field(description="Titular o especialista sugerido")
    fuentes: List[FuenteRevision] = Field(default_factory=list)


class Evidencia(BaseModel):
    parrafo: int = Field(description="Número de párrafo respaldado")
    fragmentoIds: List[str] = Field(
        description="Lista de fragmentoId reales entregados en el contexto"
    )


class Metadatos(BaseModel):
    modelo: str = Field(default="no-configurado", description="Nombre del modelo que generó la respuesta")
    usoRespaldo: bool = Field(default=False, description="True si respondió el modelo de respaldo")
    tokensEntrada: int = Field(default=0, ge=0, description="Tokens de entrada consumidos")
    tokensSalida: int = Field(default=0, ge=0, description="Tokens de salida generados")
    latenciaMs: int = Field(default=0, ge=0, description="Latencia total de la generación en ms")
    evidenciasDescartadas: int = Field(
        default=0,
        ge=0,
        description="Cantidad de fragmentoIds alucinados o inválidos descartados por guardrails",
    )


class SeccionLLM(BaseModel):
    """Estructura de salida solicitada al LLM (sin campos controlados por el servidor)."""

    estado: EstadoSeccion = Field(description="Estado de la redacción")
    texto: str = Field(description="Contenido redactado de la sección")
    faltantes: List[Faltante] = Field(
        default_factory=list, description="Lista de datos faltantes detectados"
    )
    evidencias: List[Evidencia] = Field(
        default_factory=list, description="Trazabilidad de fragmentos por párrafo"
    )


class SeccionGenerada(BaseModel):
    """Contrato C4 completo devuelto por el servicio Asistente."""

    codigo: str = Field(description="Código de la sección DdP, ej: 1.3.6")
    titulo: str = Field(description="Título de la sección")
    estado: EstadoSeccion = Field(description="Estado de la redacción")
    referencial: bool = Field(
        default=True,
        description="Marca obligatoria que indica contenido referencial (D4 / D18)",
    )
    texto: str = Field(description="Contenido redactado de la sección")
    faltantes: List[Faltante] = Field(
        default_factory=list, description="Lista de datos faltantes detectados"
    )
    evidencias: List[Evidencia] = Field(
        default_factory=list, description="Trazabilidad de fragmentos"
    )
    metadatos: Metadatos = Field(
        default_factory=Metadatos,
        description="Métricas de modelo, respaldo, tokens, latencia y guardrails",
    )

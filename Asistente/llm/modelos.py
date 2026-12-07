from typing import List, Optional, Literal
from pydantic import BaseModel, Field

class Faltante(BaseModel):
    dato: str = Field(description="Dato o información que falta en la SDI")
    motivo: str = Field(description="Por qué el SEA exige este dato")
    decisionDependiente: str = Field(description="Qué decisión técnica depende de este dato")
    responsableSugerido: str = Field(description="Titular o especialista sugerido")

class Evidencia(BaseModel):
    parrafo: int = Field(description="Número de párrafo respaldado")
    fragmentoIds: List[str] = Field(description="Lista de fragmentoId reales entregados en el contexto")

class SeccionGenerada(BaseModel):
    codigo: str = Field(description="Código de la sección DdP, ej: 1.3.6")
    titulo: str = Field(description="Título de la sección")
    estado: Literal["RESPALDADA", "PARCIAL", "SIN_INFORMACION"] = Field(description="Estado de la redacción")
    texto: str = Field(description="Contenido redactado de la sección")
    faltantes: List[Faltante] = Field(description="Lista de datos faltantes detectados")
    evidencias: List[Evidencia] = Field(description="Trazabilidad de fragmentos")
    metadatos: Optional[dict] = Field(default=None)
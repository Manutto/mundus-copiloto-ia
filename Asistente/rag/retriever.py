from typing import Literal

from langchain_core.documents import Document
from langchain_core.retrievers import BaseRetriever
from pydantic import ConfigDict, Field

from rag import recuperar


class RetrieverMundus(BaseRetriever):

    model_config = ConfigDict(extra="forbid")
    tipologia: str | None = None
    seccion_ddp: str | None = None
    fuentes: list[Literal["GUIA", "CRITERIO", "PAS", "DDP"]] | None = None
    k_guia: int = Field(default=4, ge=0, le=20)
    k_ddp: int = Field(default=4, ge=0, le=20)

    def _get_relevant_documents(self, query: str) -> list[Document]:
        fragmentos = recuperar.buscar_filtrado(
            query,
            tipologia=self.tipologia,
            seccion_ddp=self.seccion_ddp,
            fuentes=self.fuentes,
            k_guia=self.k_guia,
            k_ddp=self.k_ddp,
        )
        return [
            Document(
                id=fragmento["fragmentoId"],
                page_content=fragmento["texto"],
                metadata={clave: valor for clave, valor in fragmento.items() if clave != "texto"},
            )
            for fragmento in fragmentos
        ]

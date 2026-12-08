import secrets
import json
import sys
from pathlib import Path
from unittest.mock import Mock

import pytest
from langchain_core.documents import Document
from langchain_core.retrievers import BaseRetriever
from langchain_core.runnables import RunnableLambda
from pydantic import ValidationError

RAIZ = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(RAIZ / "Asistente"))


@pytest.fixture
def adaptador(monkeypatch):
    for nombre, valor in {"DB_NAME": "mundus_test", "DB_USER": "postgres",
                          "DB_PASSWORD": secrets.token_hex(16), "DB_PORT": "5434"}.items():
        monkeypatch.setenv(nombre, valor)
    from rag import retriever
    return retriever


def test_retriever_conserva_contrato_c3(adaptador, monkeypatch):
    ejemplo = json.loads((RAIZ / "docs/contratos/C3_fragmento.example.json").read_text(encoding="utf-8"))
    motor = Mock(return_value=[ejemplo])
    monkeypatch.setattr(adaptador.recuperar, "buscar_filtrado", motor)
    instancia = adaptador.RetrieverMundus(tipologia="b", seccion_ddp="1.3.6",
                                         fuentes=["GUIA", "DDP"], k_guia=2, k_ddp=3)
    assert isinstance(instancia, BaseRetriever)
    documentos = instancia.invoke("vida util")
    assert len(documentos) == 1
    doc = documentos[0]
    assert isinstance(doc, Document)
    assert doc.id == ejemplo["fragmentoId"]
    assert {**doc.metadata, "texto": doc.page_content} == ejemplo
    motor.assert_called_once_with("vida util", tipologia="b", seccion_ddp="1.3.6",
                                  fuentes=["GUIA", "DDP"], k_guia=2, k_ddp=3)


def test_retriever_sin_resultados(adaptador, monkeypatch):
    motor = Mock(return_value=[])
    monkeypatch.setattr(adaptador.recuperar, "buscar_filtrado", motor)
    assert adaptador.RetrieverMundus().invoke("vida util") == []
    motor.assert_called_once_with("vida util", tipologia=None, seccion_ddp=None,
                                  fuentes=None, k_guia=4, k_ddp=4)


def test_retriever_rechaza_filtros_invalidos(adaptador):
    for parametros in ({"k_guia": -1}, {"k_ddp": 21}, {"fuentes": ["RCA"]},
                       {"k_guai": 4}):
        with pytest.raises(ValidationError):
            adaptador.RetrieverMundus(**parametros)


def test_retriever_composicion_lcel(adaptador, monkeypatch):
    ejemplo = json.loads((RAIZ / "docs/contratos/C3_fragmento.example.json").read_text(encoding="utf-8"))
    monkeypatch.setattr(adaptador.recuperar, "buscar_filtrado", Mock(return_value=[ejemplo]))
    cadena = adaptador.RetrieverMundus() | RunnableLambda(
        lambda docs: [{**doc.metadata, "texto": doc.page_content} for doc in docs]
    )
    assert cadena.invoke("vida util") == [ejemplo]

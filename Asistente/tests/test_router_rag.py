import secrets
import json
import sys
from pathlib import Path
from unittest.mock import Mock

import pytest
from fastapi import FastAPI
from fastapi.testclient import TestClient

RAIZ = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(RAIZ / "Asistente"))


@pytest.fixture
def api(monkeypatch):
    for nombre, valor in {"DB_NAME": "mundus_test", "DB_USER": "postgres",
                          "DB_PASSWORD": secrets.token_hex(16), "DB_PORT": "5434"}.items():
        monkeypatch.setenv(nombre, valor)
    from rag import router
    app = FastAPI()
    app.include_router(router.router)
    return TestClient(app), router


def test_buscar_contrato_c3(api, monkeypatch):
    cliente, router = api
    ejemplo = json.loads((RAIZ / "docs/contratos/C3_fragmento.example.json").read_text(encoding="utf-8"))
    recuperar = Mock(return_value=[ejemplo])
    monkeypatch.setattr(router.recuperar, "buscar_filtrado", recuperar)
    respuesta = cliente.post("/rag/buscar", json={"consulta": "vida util", "filtros": {
        "tipologia": "b", "seccionDdp": "1.3.6", "fuentes": ["GUIA", "DDP"]},
        "kGuia": 2, "kDdp": 3})
    assert respuesta.status_code == 200
    assert respuesta.json() == [ejemplo]
    recuperar.assert_called_once_with("vida util", tipologia="b", seccion_ddp="1.3.6",
                                      fuentes=["GUIA", "DDP"], k_guia=2, k_ddp=3)


def test_buscar_por_defecto_y_sin_resultados(api, monkeypatch):
    cliente, router = api
    recuperar = Mock(return_value=[])
    monkeypatch.setattr(router.recuperar, "buscar_filtrado", recuperar)
    respuesta = cliente.post("/rag/buscar", json={"consulta": "vida util"})
    assert respuesta.status_code == 200 and respuesta.json() == []
    recuperar.assert_called_once_with("vida util", tipologia=None, seccion_ddp=None,
                                      fuentes=None, k_guia=4, k_ddp=4)


def test_buscar_legacy(api, monkeypatch):
    cliente, router = api
    buscar = Mock(return_value=[{"id": "g"}])
    monkeypatch.setattr(router.buscar, "buscar_hibrido", buscar)
    respuesta = cliente.post("/rag/buscar", json={"consulta": "vida util", "top_k": 5, "fuente_tipo": "GUIA"})
    assert respuesta.status_code == 200
    assert respuesta.json() == {"consulta": "vida util", "total": 1, "resultados": [{"id": "g"}]}
    buscar.assert_called_once_with("vida util", top_k=5, fuente_tipo="GUIA", tipologia=None,
    seccion_ddp=None)


def test_rechaza_parametros_invalidos(api, monkeypatch):
    cliente, router = api
    recuperar = Mock()
    monkeypatch.setattr(router.recuperar, "buscar_filtrado", recuperar)
    for body in [{"consulta": "   "}, {"consulta": "vida util", "kGuia": -1},
                 {"consulta": "vida util", "filtros": {"fuentes": ["RCA"]}},
                 {"consulta": "vida util", "top_k": 5, "kGuia": 2}]:
        assert cliente.post("/rag/buscar", json=body).status_code == 422
    recuperar.assert_not_called()


def test_embeber_ambos_prefijos(api, monkeypatch):
    cliente, router = api
    modelo = Mock()
    vector = [1.0] + [0.0] * 767
    modelo.encode.return_value.tolist.return_value = vector
    monkeypatch.setattr(router.buscar, "obtener_modelo", lambda: modelo)
    for tipo in ["query", "passage"]:
        respuesta = cliente.post("/rag/embeber", json={"texto": "vida util", "tipo": tipo})
        assert respuesta.status_code == 200
        assert respuesta.json() == {"modelo": router.buscar.MODELO_NOMBRE, "dimensiones": 768,
                                    "embedding": vector}
        modelo.encode.assert_called_with(f"{tipo}: vida util", normalize_embeddings=True)
    assert cliente.post("/rag/embeber", json={"texto": "vida util", "tipo": "otro"}).status_code == 422
    assert cliente.post("/rag/embeber", json={"texto": "   "}).status_code == 422


def test_main_monta_router_y_conserva_health(api, monkeypatch):
    _, router = api
    import main
    monkeypatch.setenv("PRECARGAR_EMBEDDINGS", "true")
    monkeypatch.setattr("rag.buscar.obtener_modelo", Mock())
    monkeypatch.setattr(router.recuperar, "buscar_filtrado", Mock(return_value=[]))
    with TestClient(main.app) as cliente:
        assert cliente.get("/health").json() == {"status": "ok"}
        assert cliente.post("/rag/buscar", json={"consulta": "vida util"}).json() == []
        assert "/rag/embeber" in cliente.get("/openapi.json").json()["paths"]

def test_buscar_legacy_con_filtros_ddp(api, monkeypatch):
    client, router = api
    buscar_mock = Mock(return_value=[])
    monkeypatch.setattr(router.buscar, "buscar_hibrido", buscar_mock)

    respuesta = client.post(
        "/rag/buscar",
        json={
            "consulta": "vida útil del proyecto",
            "top_k": 8,
            "fuente_tipo": "DDP",
            "tipologia": "b.",
            "seccion_ddp": "1.3.6",
        },
    )

    assert respuesta.status_code == 200
    assert respuesta.json() == {
        "consulta": "vida útil del proyecto",
        "total": 0,
        "resultados": [],
    }

    buscar_mock.assert_called_once_with(
        "vida útil del proyecto",
        top_k=8,
        fuente_tipo="DDP",
        tipologia="b.",
        seccion_ddp="1.3.6",
    )

"""Pruebas de B06 sin conexión a PostgreSQL ni descarga del modelo."""
from unittest.mock import Mock

from rag import indexar


def registro(fid="id-1", texto="a" * 80):
    return indexar.parsear_registro({
        "id": fid, "texto": texto, "fuente": {"tipo": "DDP", "id": 1},
        "tipologia": "b", "seccion_ddp": "1.3.6", "expediente_id": "exp-1",
        "metadatos": {"pagina_pdf": 2},
    })


def test_descarta_textos_cortos_y_conserva_metadatos():
    assert registro(texto="a" * 79) is None
    item = registro()
    assert item["tipologia"] == "b"
    assert item["seccion_ddp"] == "1.3.6"
    assert item["expediente_id"] == "exp-1"
    assert item["pagina"] == 2
    assert item["id"] == "id-1"


def test_no_recalcula_fragmento_sin_cambios():
    item = registro()
    cursor = Mock()
    cursor.fetchall.return_value = [(item["id"], item["sha256_texto"], indexar.MODELO_NOMBRE)]
    modelo = Mock()
    assert indexar.insertar_lote(cursor, modelo, [item]) == 0
    modelo.encode.assert_not_called()


def test_vectoriza_solo_nuevos_o_modificados():
    igual = registro("igual")
    cambiado = registro("cambiado")
    nuevo = registro("nuevo")
    cursor = Mock()
    cursor.fetchall.return_value = [
        (igual["id"], igual["sha256_texto"], indexar.MODELO_NOMBRE),
        (cambiado["id"], "hash-anterior", indexar.MODELO_NOMBRE),
    ]
    modelo = Mock()
    vector = Mock()
    vector.tolist.return_value = [0.0] * 768
    modelo.encode.return_value = [vector, vector]
    assert indexar.insertar_lote(cursor, modelo, [igual, cambiado, nuevo]) == 2
    modelo.encode.assert_called_once_with(
        ["passage: " + cambiado["texto"], "passage: " + nuevo["texto"]],
        batch_size=2, normalize_embeddings=True, show_progress_bar=False,
    )
    sql, filas = cursor.executemany.call_args.args
    assert "ON CONFLICT (id) DO UPDATE" in sql
    assert [fila[0] for fila in filas] == ["cambiado", "nuevo"]

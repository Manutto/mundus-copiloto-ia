import shutil

import pytest
import yaml

import agente_comun as ac
import validar_plantillas as vp


@pytest.fixture
def plantillas_tmp(tmp_path, monkeypatch):
    """Copia la plantilla real a una carpeta temporal para modificarla en cada prueba."""
    destino = tmp_path / "plantillas"
    shutil.copytree(ac.PLANTILLAS, destino)
    monkeypatch.setattr(ac, "PLANTILLAS", destino)
    return destino


def modificar(carpeta, cambio):
    ruta = carpeta / "redaccion_seccion.yaml"
    datos = yaml.safe_load(ruta.read_text(encoding="utf-8"))
    cambio(datos)
    ruta.write_text(yaml.safe_dump(datos, allow_unicode=True), encoding="utf-8")


def test_las_plantillas_del_repo_son_validas():
    assert vp.validar() == []


def test_falla_si_falta_un_campo_obligatorio(plantillas_tmp):
    modificar(plantillas_tmp, lambda d: d.pop("version"))
    errores = vp.validar()
    assert any("faltan campos ['version']" in e for e in errores)


def test_falla_si_el_texto_no_trae_una_regla_de_mundus(plantillas_tmp):
    modificar(plantillas_tmp, lambda d: d.update(plantilla=d["plantilla"].replace("No inventes cifras.", "")))
    assert any("sin_cifras_inventadas" in e for e in vp.validar())


def test_falla_si_no_declara_una_regla(plantillas_tmp):
    modificar(plantillas_tmp, lambda d: d.update(reglas=["referencial"]))
    assert any("faltan reglas de Mundus" in e for e in vp.validar())


def test_falla_si_usa_una_variable_que_el_orquestador_no_entrega(plantillas_tmp):
    modificar(plantillas_tmp, lambda d: d.update(plantilla=d["plantilla"] + "\n{inventada}"))
    assert any("variables" in e and "inventada" in e for e in vp.validar())


def test_falla_si_el_prompt_supera_el_tope_de_tokens(tmp_path, monkeypatch):
    presupuestos = ac.leer_yaml(ac.PRESUPUESTOS)
    presupuestos["tokens_entrada_max_por_seccion"] = 10
    ruta = tmp_path / "presupuestos.yaml"
    ruta.write_text(yaml.safe_dump(presupuestos), encoding="utf-8")
    monkeypatch.setattr(ac, "PRESUPUESTOS", ruta)
    assert any("tope 10" in e for e in vp.validar())


def test_falla_con_un_proposito_sin_validacion(plantillas_tmp):
    (plantillas_tmp / "juez.yaml").write_text(
        "version: '1'\nproposito: juez\nplantilla: 'Evalúa {texto}'\n", encoding="utf-8"
    )
    assert any("'juez' no tiene validación" in e for e in vp.validar())


def test_falla_si_no_hay_plantillas(tmp_path, monkeypatch):
    monkeypatch.setattr(ac, "PLANTILLAS", tmp_path)
    assert vp.validar() and "no hay plantillas" in vp.validar()[0]

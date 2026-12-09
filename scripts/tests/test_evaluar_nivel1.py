import json
from datetime import datetime

import docx
import openpyxl
import pytest

import agente_comun as ac
import evaluar_nivel1 as n1

PENDIENTES = [{"codigo": "vida_util", "responsable": "Titular", "plazo": "2026-12-15"}]
ETIQUETAS = {"vida_util": "Vida útil del proyecto"}


def crear_word(ruta, parrafos, encabezado="Información referencial elaborada con los antecedentes del titular"):
    documento = docx.Document()
    documento.sections[0].header.paragraphs[0].text = encabezado
    for p in parrafos:
        documento.add_paragraph(p)
    documento.save(ruta)
    return ruta


def crear_excel(ruta, encabezado, filas):
    libro = openpyxl.Workbook()
    hoja = libro.active
    hoja.append(["Solicitud de información"])
    hoja.append(encabezado)
    for f in filas:
        hoja.append(f)
    libro.save(ruta)
    return ruta


ENCABEZADO = ["Sección DdP", "Información requerida", "Estado", "Observación o decisión dependiente", "Responsable", "Plazo"]


def test_creacion_acepta_la_v1():
    assert n1.chequear_creacion(201, {"version": 1, "motivoCambio": "CREACION", "proyectoId": 7}) == []


@pytest.mark.parametrize(
    "status,cuerpo,texto",
    [
        (400, {}, "respondió 400"),
        (201, {"version": 2, "motivoCambio": "CREACION", "proyectoId": 7}, "versión 1"),
        (201, {"version": 1, "motivoCambio": "REVISION_CLIENTE", "proyectoId": 7}, "CREACION"),
        (201, {"version": 1, "motivoCambio": "CREACION"}, "proyectoId"),
    ],
)
def test_creacion_detecta_errores(status, cuerpo, texto):
    assert any(texto in e for e in n1.chequear_creacion(status, cuerpo))


def test_prompts_detecta_orden_distinto_y_reglas_faltantes():
    bien = "información referencial. no incluyas referencias a fuentes. usa solo los datos entregados. no inventes cifras [pendiente:"
    prompts = [{"codigo": "1.2", "texto": bien}, {"codigo": "1.1", "texto": "sin reglas"}]
    errores = n1.chequear_prompts(["1.1", "1.2"], prompts)
    assert any("orden distintos" in e for e in errores)
    assert any("sección 1.1 no incluye" in e for e in errores)


def test_word_valido(tmp_path):
    assert n1.chequear_word(crear_word(tmp_path / "a.docx", ["La línea tiene 12 km."])) == []


def test_word_sin_marca_referencial(tmp_path):
    ruta = crear_word(tmp_path / "a.docx", ["Texto."], encabezado="Borrador")
    assert any("marca" in e for e in n1.chequear_word(ruta))


@pytest.mark.parametrize("texto", ["Fuente: SEA, 2025", "ver https://sea.gob.cl", "como indica [3]",
                                   "según la guía de líneas", "en la pág. 49"])
def test_word_con_referencias_a_fuentes(tmp_path, texto):
    ruta = crear_word(tmp_path / "a.docx", [texto])
    assert any("referencia a fuentes" in e for e in n1.chequear_word(ruta))


def test_word_que_no_abre(tmp_path):
    ruta = tmp_path / "roto.docx"
    ruta.write_bytes(b"no es un docx")
    assert "no abre" in n1.chequear_word(ruta)[0]


def test_excel_valido_con_plazo_como_fecha(tmp_path):
    ruta = crear_excel(tmp_path / "f.xlsx", ENCABEZADO,
                       [["1.3.6", "Vida útil del proyecto", "Pendiente", "Fase de cierre", "Titular", datetime(2026, 12, 15)]])
    assert n1.chequear_excel(ruta, PENDIENTES, ETIQUETAS) == []


def test_excel_sin_columna_de_la_sdi(tmp_path):
    ruta = crear_excel(tmp_path / "f.xlsx", ENCABEZADO[:-1], [])
    assert "falta la columna 'Plazo'" in n1.chequear_excel(ruta, PENDIENTES, ETIQUETAS)[0]


def test_excel_sin_el_pendiente(tmp_path):
    ruta = crear_excel(tmp_path / "f.xlsx", ENCABEZADO, [])
    assert "no está en el Excel" in n1.chequear_excel(ruta, PENDIENTES, ETIQUETAS)[0]


def test_excel_con_responsable_o_plazo_distintos(tmp_path):
    ruta = crear_excel(tmp_path / "f.xlsx", ENCABEZADO,
                       [["1.3.6", "Vida útil del proyecto", "Pendiente", "", "Mundus", "2026-12-20"]])
    errores = n1.chequear_excel(ruta, PENDIENTES, ETIQUETAS)
    assert any("responsable" in e for e in errores) and any("plazo" in e for e in errores)


def test_registro_exige_la_version_del_agente():
    assert n1.chequear_registro({"versionAgente": "abc123"}) == []
    assert n1.chequear_registro({}) != []


class BackendFalso:
    """Simula la API de Mundus: crea la v1 y, si se pide, el pre-informe con su Word y Excel."""

    def __init__(self, carpeta, creacion_status=201):
        self.carpeta = carpeta
        self.creacion_status = creacion_status
        self.proyecto = None
        caso = ac.casos()[0]
        filas = [["", ETIQUETAS_CATALOGO.get(p["codigo"], p["codigo"]), "Pendiente", "", p["responsable"], p["plazo"]]
                 for p in caso["esperado"]["pendientes"]]
        self.excel = crear_excel(carpeta / "f.xlsx", ENCABEZADO, filas).read_bytes()
        self.word = crear_word(carpeta / "w.docx", ["Texto de prueba."]).read_bytes()
        self.consultas_estado = 0

    def __call__(self, metodo, url, cuerpo=None):
        if metodo == "POST" and url.endswith("/api/mundus/proyectos"):
            self.proyecto = {**cuerpo, "proyectoId": 7, "version": 1, "motivoCambio": "CREACION"}
            return self.creacion_status, json.dumps(self.proyecto).encode()
        if metodo == "GET" and url.endswith("/api/mundus/proyectos/7"):
            return 200, json.dumps(self.proyecto).encode()
        if metodo == "POST" and url.endswith("/proyectos/7/preinformes"):
            return 202, json.dumps({"id": 3, "estado": "GENERANDO"}).encode()
        if metodo == "GET" and url.endswith("/preinformes/3"):
            self.consultas_estado += 1
            return 200, json.dumps({"id": 3, "estado": "LISTO", "versionAgente": "abc123"}).encode()
        if url.endswith("/preinformes/3/docx"):
            return 200, self.word
        if url.endswith("/preinformes/3/faltantes.xlsx"):
            return 200, self.excel
        return 404, b"{}"


ETIQUETAS_CATALOGO = {c["codigo"]: c["etiqueta"] for c in ac.leer_json(ac.CATALOGO)["campos"]}


def test_caso_sin_llm_deja_los_chequeos_d26_pendientes(tmp_path, monkeypatch):
    monkeypatch.setattr(n1, "pedir", BackendFalso(tmp_path))
    r = n1.evaluar_caso("http://api", ac.casos()[0], completo=False)
    assert r["chequeos"] == {
        "entrada_v1": n1.OK, "prompts_orden_c1": n1.OK,
        "word": n1.PENDIENTE, "excel_faltantes": n1.PENDIENTE, "registro_version_agente": n1.PENDIENTE,
    }


def test_caso_completo_revisa_word_excel_y_registro(tmp_path, monkeypatch):
    monkeypatch.setattr(n1.time, "sleep", lambda s: None)
    backend = BackendFalso(tmp_path)
    monkeypatch.setattr(n1, "pedir", backend)
    r = n1.evaluar_caso("http://api", ac.casos()[0], completo=True)
    assert set(r["chequeos"].values()) == {n1.OK}, r["errores"]
    assert backend.consultas_estado == 1


def test_caso_falla_si_el_backend_rechaza_la_entrada(tmp_path, monkeypatch):
    monkeypatch.setattr(n1, "pedir", BackendFalso(tmp_path, creacion_status=400))
    r = n1.evaluar_caso("http://api", ac.casos()[0], completo=False)
    assert r["chequeos"] == {"entrada_v1": n1.FALLA}


def test_main_devuelve_1_si_algo_falla(tmp_path, monkeypatch):
    monkeypatch.setattr(n1, "SALIDA", tmp_path / "n1.json")
    monkeypatch.setattr(n1, "pedir", BackendFalso(tmp_path, creacion_status=400))
    assert n1.main(["--api", "http://api"]) == 1
    monkeypatch.setattr(n1, "pedir", BackendFalso(tmp_path))
    assert n1.main(["--api", "http://api"]) == 0
    assert (tmp_path / "n1.json").exists()


def test_main_no_acepta_la_ruta_de_salida():
    with pytest.raises(SystemExit):
        n1.main(["--salida", "../fuera.json"])

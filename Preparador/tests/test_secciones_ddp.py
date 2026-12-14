import json
import sys
import unittest
from contextlib import nullcontext, redirect_stdout
from io import StringIO
from tempfile import TemporaryDirectory
from types import SimpleNamespace
from unittest.mock import patch
from pathlib import Path

PREPARADOR = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(PREPARADOR))
from secciones_ddp import equivalencias_ddp, leer_indice, main, procesar


class EquivalenciasDdpTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        ruta = PREPARADOR.parent / "Backend/src/main/resources/sdi/estructura_ddp.json"
        cls.catalogo = json.loads(ruta.read_text(encoding="utf8"))["secciones"]

    def test_variantes_de_titulo_dia(self):
        indice = [
            ("3.3.1", "Nombre del Proyecto", 13),
            ("3.3.6", "Vida útil del proyecto o actividad", 15),
            ("3.5.2", "Obras Temporales", 44),
            ("3.5.3", "Instalaciones permanentes", 50),
            ("3.5.4", "Superficie de obras temporales", 51),
        ]
        self.assertEqual(
            equivalencias_ddp(indice, "DIA", self.catalogo),
            [["1.3.1"], ["1.3.6"], ["1.6.1"], ["1.6.2"], []],
        )

    def test_desambigua_obras_personal_y_suministros_segun_la_fase(self):
        indice = [
            ("1.6", "Descripción de la fase de construcción", 47),
            ("1.6.1", "Partes, obras y acciones asociadas", 48),
            ("1.6.4", "Mano de obra requerida", 56),
            ("1.6.5", "Provisión suministros básicos", 57),
            ("1.6.8", "Residuos líquidos", 58),
            ("1.7", "Descripción de actividades de la fase de operación", 63),
            ("1.7.1", "Partes, obras y acciones asociadas", 64),
            ("1.7.4", "Mano de obra requerida", 66),
            ("1.7.5", "Provisión suministros básicos", 69),
            ("1.7.8", "Residuos líquidos", 72),
            ("1.8", "Descripción fase de cierre", 73),
            ("1.8.1", "Partes, obras y acciones asociadas", 74),
        ]
        self.assertEqual(
            equivalencias_ddp(indice, "DIA", self.catalogo),
            [["1.7"], ["1.7.1"], ["1.7.4"], ["1.7.5"], ["1.7.9"],
             ["1.8"], ["1.8.1"], ["1.8.4"], ["1.8.6"], ["1.8.11"],
             ["1.9"], ["1.9.1"]],
        )

    def test_el_numero_solo_no_resuelve_una_seccion_ambigua(self):
        indice = [("1.7.1", "Partes, obras y acciones asociadas", 16),
                  ("1.7.8", "Cantidad y manejo de residuos sólidos", 20)]
        self.assertEqual(equivalencias_ddp(indice, "DIA", self.catalogo), [[], []])

    def test_eia_conserva_la_equivalencia_multiple(self):
        indice = [("1.7.8", "Cantidad y manejo de residuos, productos químicos y otras sustancias", 28)]
        self.assertEqual(equivalencias_ddp(indice, "EIA", self.catalogo),
                         [["1.7.8", "1.7.9", "1.7.10"]])


    def test_todos_los_formatos_del_indice_y_entrada_sin_pagina(self):
        paginas = [["Índice de contenidos", "1 Descripción de Proyecto . . . 2",
                    "1.1 Localización (parte inicial) 3", "1.2 Construcción 1- 4",
                    "1.3 Operación 5", "1.4 Sección sin página", "Índice de tablas"]]
        indice, pendientes, ultima = leer_indice(paginas)
        self.assertEqual(indice, [
            ("1", "Descripción de Proyecto", 2), ("1.1", "Localización (parte inicial)", 3),
            ("1.2", "Construcción", 4), ("1.3", "Operación", 5),
        ])
        self.assertEqual(pendientes, [("1.4", "Sección sin página")])
        self.assertEqual(ultima, 1)

    def test_fragmenta_un_capitulo_y_conserva_procedencia_y_offsets(self):
        ficha = {
            "expediente": "987", "expediente_oficial": "987", "sha256": "a" * 64,
            "titulo_capitulo": "Descripción", "nombre": "Proyecto de prueba",
            "forma_presentacion": "DIA", "tipologia_seia": "b.1",
            "pdf": "https://seia.sea.gob.cl/documento.pdf", "archivo": "documento.pdf",
        }
        texto = "1.1 Vida útil del proyecto\n" + "energía del proyecto 🌱 " * 140
        paginas = [
            "Índice\n1 Descripción de Proyecto ........ 1\n1.1 Vida útil del proyecto ........ 2"
            "\n1.2 Sección sin localizar ........ 4\nÍndice de tablas",
            "Página 1\n1 Descripción de Proyecto\nAntecedentes generales suficientes.",
            "Página 2\n" + texto,
            "Página 3\nNo se incluye otro título en la página.",
            "Página 4\nEl documento termina aquí.",
        ]
        filas, detalle, pendientes = procesar(ficha, paginas, {3: "OCR_REVISAR"}, self.catalogo)
        self.assertEqual([r[-1] for r in detalle], [2, 3, None])
        self.assertEqual(pendientes, [])
        segmentos = [fila for fila in filas if fila["metadatos"]["pagina_pdf"] == 3]
        self.assertGreater(len(segmentos), 1)
        us = texto.strip().encode("utf-16-le")
        for fila in segmentos:
            self.assertEqual(fila["metadatos"]["pagina_impresa"], 2)
            self.assertEqual(fila["metadatos"]["secciones_ddp"], ["1.3.6"])
            self.assertIn("OCR_REVISAR", fila["alertas"])
            self.assertEqual(us[fila["offset_inicio"] * 2:fila["offset_fin"] * 2].decode("utf-16-le"),
                             fila["texto"])
        with self.assertRaisesRegex(ValueError, "No se encontró el índice"):
            procesar(ficha, ["Documento sin índice"])

    def test_solicitud_json_reporta_ocr_y_su_confianza(self):
        ficha = {
            "expediente": "987", "sha256": "a" * 64, "titulo_capitulo": "Descripción",
            "nombre": "Proyecto de prueba", "forma_presentacion": "DIA", "tipologia_seia": "b.1",
        }
        solicitud = {"ficha": ficha, "catalogo": self.catalogo, "paginas": [
            "Índice de contenidos\n1 Descripción de Proyecto ........... 2\nÍndice de tablas", "", "", "",
        ]}
        resultados = [
            ("1 Descripción de Proyecto\nTexto de ejemplo por OCR.", 65, None, None),
            ("Continuación de la descripción del proyecto.", 90, None, None),
            OSError("OCR no disponible en la página"),
        ]
        fake_pdf = SimpleNamespace(PdfDocument=lambda _: nullcontext(object()))
        def ocr_page(_documento, pagina):
            resultado = resultados[pagina - 1]
            if isinstance(resultado, OSError):
                raise resultado
            return resultado
        with TemporaryDirectory() as tmp, redirect_stdout(StringIO()) as out:
            archivo = Path(tmp) / "entrada.json"
            archivo.write_text(json.dumps(solicitud), encoding="utf8")
            with patch.dict(sys.modules, pypdfium2=fake_pdf, extractor=SimpleNamespace(ocr_page=ocr_page)):
                main(archivo, Path(tmp) / "prueba.pdf")
        parsed = json.loads(out.getvalue())
        self.assertEqual(parsed["secciones_detectadas"], 1)
        self.assertEqual(parsed["paginas_ocr"], 2)
        self.assertEqual(parsed["paginas_sin_texto"], 1)
        self.assertIn("OCR_BAJA_CONFIANZA", parsed["fragmentos"][0]["alertas"])
        self.assertIn("OCR_REVISAR", parsed["fragmentos"][1]["alertas"])

    def test_equivalencias_de_fechas_y_residuos_por_fase(self):
        indice = [
            ("3", "Fase de Operación", 10),
            ("3.1", "Fecha de inicio y término", 11),
            ("3.2", "Actividades de mantención", 12),
            ("3.3", "Productos químicos y otras sustancias", 13),
        ]
        self.assertEqual(equivalencias_ddp(indice, "DIA", self.catalogo),
                         [["1.8"], ["1.8.2"], ["1.8.5"], ["1.8.12"]])
        self.assertEqual(
            equivalencias_ddp([("1.3.1", "Nombre alternativo", 2)], "DIA", self.catalogo, True),
            [["1.3.1"]],
        )


if __name__ == "__main__":
    unittest.main()

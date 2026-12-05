import json
import sys
import unittest
from pathlib import Path

PREPARADOR = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(PREPARADOR))
from secciones_ddp import equivalencias_ddp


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


if __name__ == "__main__":
    unittest.main()

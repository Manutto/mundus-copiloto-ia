import argparse
import contextlib
import io
import tempfile
import unittest
from pathlib import Path
from datos import download

class FakeApi:
    def __init__(self,waiting=False):self.waiting=waiting;self.jobs=0
    def call(self,path):
        if path=='/api/datos/proyectos':return [{'expediente_id':'1'}]
        if path=='/api/datos/proyectos/1':return {'documentos':[{'id':1,'estado':'PENDIENTE','url':'https://snifa.sma.gob.cl/General/Descargar/1'}]}
        if path=='/api/datos/fuentes':return [{'host':'snifa.sma.gob.cl','en_espera':True}] if self.waiting else []
        if path=='/api/datos/resumen':return {'llm_conectada':False}
        raise AssertionError(path)
    def job(self,path):
        self.jobs+=1
        return {'estado':'CON_ALERTAS','resultado':{'intentados':1,'documentos_intentados':[1],'espera_fuente':{'host':'snifa.sma.gob.cl'}}}

class CliTests(unittest.TestCase):
    def args(self,root):return argparse.Namespace(proyectos=None,max_documentos=100,fuente='SNIFA',reintentar_errores=True,informe=str(root/'operacion.json'))
    def test_no_solicita_documentos_si_el_portal_esta_en_espera(self):
        with tempfile.TemporaryDirectory() as folder,contextlib.redirect_stdout(io.StringIO()):
            api=FakeApi(True);download(api,self.args(Path(folder)));self.assertEqual(0,api.jobs)
    def test_detiene_lote_al_recibir_limite_de_la_fuente(self):
        with tempfile.TemporaryDirectory() as folder,contextlib.redirect_stdout(io.StringIO()):
            api=FakeApi();download(api,self.args(Path(folder)));self.assertEqual(1,api.jobs)

if __name__=='__main__':unittest.main()

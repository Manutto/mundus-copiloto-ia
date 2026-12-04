import hashlib
import json
import tempfile
import unittest
from pathlib import Path
from paquete_datos import exportar,verificar,motivo_exclusion,id_fragmento


class FakeApi:
    def call(self,path):
        if path=='/api/guias?limite=500':return [{'tipo_documento':'GUIA','id_documento':1,'datos':{'nombre':'Prueba'}}]
        if path.startswith('/api/guias/preparacion/documentos/'):
            text='Texto á 🌳 condicionado.'
            return {'documento':{'sha256_pdf':'a'*64},'preparacion':{},'paginas':[{'pagina_pdf':1,'texto_limpio':text,'alertas':[]}],'fragmentos':[{'pagina_inicio':1,'offset_inicio':0,'offset_fin':len(text.encode('utf-16-le'))//2,'texto':text,'sha256_texto':hashlib.sha256(text.encode()).hexdigest()}]}
        if path in ('/api/datos/proyectos','/api/datos/guias-pas','/api/datos/fuentes'):return []
        if path=='/api/datos/resumen':return {'llm_conectada':False}
        raise AssertionError(path)


class PaqueteTests(unittest.TestCase):
    def test_paquete_portable_se_verifica_sin_api_y_rechaza_texto_alterado(self):
        with tempfile.TemporaryDirectory() as folder:
            root=Path(folder);manifest=exportar(FakeApi(),root)
            self.assertFalse(manifest['validado_para_llm']);self.assertEqual(1,manifest['archivos']['fragmentos.jsonl']['registros'])
            self.assertTrue(verificar(root)['integridad_archivos_verificada'])
            with (root/'fragmentos.jsonl').open('a',encoding='utf8') as file:file.write('{}\n')
            with self.assertRaises(ValueError):verificar(root)
    def test_identidad_determinista_y_separacion_de_fuentes_inciertas(self):
        self.assertEqual(id_fragmento('v1','b1',0,4,'hola'),id_fragmento('v1','b1',0,4,'hola'))
        self.assertNotEqual(id_fragmento('v1','b1',0,4,'hola'),id_fragmento('v2','b1',0,4,'hola'))
        self.assertEqual('RELACION_CON_PROYECTO_NO_VERIFICADA',motivo_exclusion({'metadatos':{'relacion_expediente':'NO_VERIFICADA'}},[]))
        self.assertEqual('OCR_REQUIERE_CORRECCION',motivo_exclusion({},['OCR_BAJA_CONFIANZA']))
        self.assertIsNone(motivo_exclusion({},['TABLA_REQUIERE_REVISION']))
    def test_no_sobrescribe_un_paquete_existente(self):
        with tempfile.TemporaryDirectory() as folder:
            root=Path(folder);(root/'original.txt').write_text('Conservar',encoding='utf8')
            with self.assertRaises(ValueError):exportar(FakeApi(),root)


if __name__=='__main__':unittest.main()

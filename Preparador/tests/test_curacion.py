import hashlib
import unittest
from curacion_datos import normalizar_reglamento,normalizar_menciones,revisar_permiso,unidades_seccion


def chunk(project='1'):
    text='El órgano informa conforme; falta el acto sectorial. 🌳'
    return {'id':'c','fuente_id':'f','texto':text,'sha256_texto':hashlib.sha256(text.encode()).hexdigest(),
            'offset_inicio':0,'offset_fin':len(text.encode('utf-16-le'))//2,'metadatos':{'expediente_id':project,'pagina_pdf':1},
            'bloque_id':'p1-b1','alertas':[],'fuente':{'tipo':'RCA'}}


def revision():
    return {'id':'r','expediente_id':'1','articulo':'140','reglamento':'DS 40/2012',
            'aplicabilidad':'APLICABLE_SEGUN_DOCUMENTO','otorgamiento_sectorial':'NO_ACREDITADO_EN_FUENTES_REVISADAS',
            'evidencias':[{'fragmento_id':'c','papel':'PRONUNCIAMIENTO_REFERIDO'}]}


class CuracionTests(unittest.TestCase):
    def test_conformidad_ambiental_no_acredita_otorgamiento_sectorial(self):
        r=revision();r['otorgamiento_sectorial']='OTORGADO'
        with self.assertRaisesRegex(ValueError,'no prueba el otorgamiento'):
            revisar_permiso(r,{'c':chunk()},{'1':{'atributos':{}}},[])

    def test_no_admite_cita_de_otro_expediente(self):
        with self.assertRaisesRegex(ValueError,'otro proyecto'):
            revisar_permiso(revision(),{'c':chunk('2')},{'1':{'atributos':{}}},[])

    def test_no_admite_fuente_con_relacion_sin_verificar(self):
        c=chunk();c['fuente']['relacion_expediente']='NO_VERIFICADA'
        with self.assertRaisesRegex(ValueError,'sin verificar'):
            revisar_permiso(revision(),{'c':c},{'1':{'atributos':{}}},[])

    def test_no_requiere_pide_resuelvo_expreso_y_alcance_general(self):
        r=revision();r['aplicabilidad']='NO_REQUIERE_PAS_SEGUN_RCA';r['articulo']=None
        with self.assertRaisesRegex(ValueError,'ausencia de menciones'):
            revisar_permiso(r,{'c':chunk()},{'1':{'atributos':{}}},[])
        r['evidencias'][0]['papel']='RESUELVO_EXPRESO_NO_REQUIERE'
        with self.assertRaises(ValueError):revisar_permiso(r,{'c':chunk()},{'1':{'atributos':{}}},[])
        c=chunk();c['texto']='El proyecto no requiere de los permisos ambientales sectoriales.'
        c['sha256_texto']=hashlib.sha256(c['texto'].encode()).hexdigest();c['offset_fin']=len(c['texto'])
        row=revisar_permiso(r,{'c':c},{'1':{'atributos':{}}},[])
        self.assertFalse(row['validacion_tecnica_humana'])
        self.assertEqual('PROYECTO_Y_DOCUMENTOS_CITADOS',row['alcance'])

    def test_normaliza_alias_sin_mezclar_decretos_o_regimen_desconocido(self):
        self.assertEqual('DS 95/2001',normalizar_reglamento('DS 95/01'))
        def item(law):
            return {'expediente_id':'1','matriz_id':3,'relacion':{'reglamento_en_citas':law,'articulo':'93','evidencias':[{'id':1}]}}
        result=normalizar_menciones([item('DS 95/01'),item('DS 95/2001'),item('DS 40/2012'),item('NO_IDENTIFICADO')])
        self.assertEqual(3,len(result));self.assertEqual(1,len(result[0]['evidencias']))

    def test_preserva_condiciones_recomendaciones_y_citas_utf16_entre_paginas(self):
        texts=['6. Contenidos\na) Generales\na.1 Planos 🌳\nSe recomienda plano amplio.\n',
               'En caso de intervención, deberá justificar.\na.2 Residuos\nNo aplica sin residuos.\n']
        fragments=[{'pagina_pdf':i+1,'offset_inicio':9,'texto':t,'alertas_pagina':[]} for i,t in enumerate(texts)]
        section={'seccion':{'fragmentos':fragments,'id':'s','categoria':'CONTENIDOS_TECNICOS_FORMALES','titulo':'Contenido'},
                 'sha256_pdf':'a'*64,'guia_pas_id':1,'articulo':'140','version_pdf':1,'reglamento_referencia':'DS 40/2012',
                 'vigencia_catalogo':'Vigente','advertencia_temporal':'No acredita edición histórica'}
        units=unidades_seccion(section);unit=next(u for u in units if u['literal']=='a.1')
        self.assertIn('Se recomienda',unit['texto']);self.assertIn('En caso de intervención',unit['texto'])
        self.assertEqual('a)',unit['literal_padre']);self.assertEqual(2,len(unit['citas']))
        self.assertEqual('\n'.join(texts),''.join(u['texto'] for u in units))
        for cite in unit['citas']:
            raw=texts[cite['pagina_pdf']-1].encode('utf-16-le')
            self.assertEqual(cite['texto'],raw[(cite['offset_inicio']-9)*2:(cite['offset_fin']-9)*2].decode('utf-16-le'))

    def test_referencia_a_rango_de_literales_no_se_convierte_en_titulo(self):
        text='6. Contenidos\na.1 Planos\nLeer requisitos\na.1 hasta a.9\nConservar la referencia.\n'
        section={'seccion':{'fragmentos':[{'pagina_pdf':1,'offset_inicio':0,'texto':text,'alertas_pagina':[]}],'id':'s','categoria':'C','titulo':'T'},
                 'sha256_pdf':'a','guia_pas_id':1,'articulo':'140','version_pdf':1,'reglamento_referencia':'NO_IDENTIFICADO','vigencia_catalogo':None,'advertencia_temporal':'T'}
        self.assertEqual(1,sum(u['literal']=='a.1' for u in unidades_seccion(section)))


if __name__=='__main__':unittest.main()

"""Captura acotada de tres fuentes públicas para ampliar el catálogo fuera del piloto PAS."""
import argparse
import hashlib
import json
import re
from datetime import datetime, timezone
from html.parser import HTMLParser
from pathlib import Path
from urllib.request import Request, urlopen

FUENTES=[
    {'id':'providencia-bnup-vecinos','url':'https://transparencia.providencia.cl/Carpeta/VerTablaV/277792',
     'organismo':'Municipalidad de Providencia','tipo':'TRAMITE_MUNICIPAL','fecha_actualizacion_declarada':'2026-09-14',
     'ancla':'Permisos de Ocupación y Ruptura en el Bien Nacional de Uso Público',
     'alcance':'Ficha dirigida a vecinos residentes; no extender automáticamente a empresas u obras del Estado.',
     'requisitos_descriptivos':[{'antecedente':'Croquis o plano aprobado por DOM','condicion':'Nuevo acceso vehicular'},
                               {'antecedente':'Garantía calculada al solicitar el permiso','condicion':'Obras de ruptura de BNUP, cuando corresponda'},
                               {'antecedente':'Comprobante de derechos municipales','condicion':'Cuando corresponda según el trámite'}]},
    {'id':'providencia-edificacion','url':'https://www.providencia.cl/provi/municipalidad/servicios/obras-municipales/permiso-de-edificacion',
     'organismo':'Municipalidad de Providencia','tipo':'ORIENTACION_DOM','fecha_actualizacion_declarada':None,
     'ancla':'Permiso de Edificación',
     'alcance':'Orientación municipal de edificación y acceso a formularios. Los antecedentes dependen de la materia; no es una lista universal para plazas.',
     'requisitos_descriptivos':[{'antecedente':'Consultar formularios DOM de MINVU y antecedentes de la OGUC','condicion':'Según materia y características de la solicitud; pendiente de contraste de normas vigentes'}]},
    {'id':'sea-certificados-pas','url':'https://www.sea.gob.cl/pas-sin-tramite',
     'organismo':'Servicio de Evaluación Ambiental','tipo':'EXPLICACION_CERTIFICADOS','fecha_actualizacion_declarada':None,
     'ancla':'PAS sin + trámite',
     'alcance':'La explicación del SEA distingue certificados de PAS únicamente ambientales y mixtos. No usar un certificado ambiental como prueba universal de autorización sectorial final.',
     'requisitos_descriptivos':[]}
]


class TextoHTML(HTMLParser):
    def __init__(self):super().__init__();self.skip=0;self.parts=[]
    def handle_starttag(self,tag,attrs):
        if tag in ('script','style'):self.skip+=1
    def handle_endtag(self,tag):
        if tag in ('script','style') and self.skip:self.skip-=1
    def handle_data(self,text):
        if not self.skip:self.parts.append(text)
    def texto(self):return re.sub(r'\s+',' ',' '.join(self.parts)).strip()


def capturar(out,snapshots,entrada=None):
    if out.exists():raise ValueError('Usa un archivo nuevo para conservar capturas previas')
    snapshots.mkdir(parents=True,exist_ok=True);results=[]
    for source in FUENTES:
        final_url=source['url']
        if entrada is not None:
            raw=(entrada/(source['id']+'.html')).read_bytes();charset='utf-8'
        else:
            with urlopen(Request(source['url'],headers={'User-Agent':'Mundus-PreparacionDocumental/1.0'}),timeout=60) as response:
                raw=response.read(2_000_001);charset=response.headers.get_content_charset() or 'utf-8';final_url=response.url
        if len(raw)>2_000_000:raise ValueError('Fuente supera el límite de captura')
        html=raw.decode(charset)
        parser=TextoHTML();parser.feed(html);text=parser.texto();start=text.find(source['ancla'])
        if start<0:raise ValueError('No se localizó el título esperado: '+source['id'])
        captured=datetime.now(timezone.utc).isoformat();digest=hashlib.sha256(raw).hexdigest()
        path=snapshots/(source['id']+'-'+digest+'.html');path.write_bytes(raw)
        row=dict(source,consultado_en=captured,url_final=final_url,sha256_html=digest,
                 cita={'texto':source['ancla'],'offset_inicio':start,'offset_fin':start+len(source['ancla']),
                       'offset_unidad':'UNICODE_CODEPOINT','offset_sobre':'HTML_NORMALIZADO_POR_TextoHTML_v1'},
                 aplicabilidad_proyectos_piloto='NO_EVALUADA',vigencia_normativa='NO_VERIFICADA',
                 revision_tecnica_humana=False,validado_para_llm=False)
        results.append(row)
    out.parent.mkdir(parents=True,exist_ok=True)
    out.write_text(''.join(json.dumps(r,ensure_ascii=False,sort_keys=True)+'\n' for r in results),encoding='utf8')
    return {'fuentes_capturadas':len(results),'archivo':str(out),'llm_conectada':False}


if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('--salida',required=True,type=Path);p.add_argument('--capturas',required=True,type=Path)
    p.add_argument('--entrada-html',type=Path,help='Importar capturas obtenidas con un cliente HTTPS de confianza; sin solicitudes de red')
    a=p.parse_args();print(json.dumps(capturar(a.salida,a.capturas,a.entrada_html),ensure_ascii=False))

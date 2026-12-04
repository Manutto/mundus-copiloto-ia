"""Administración de datos por API, sin frontend, LLM ni dependencias de Python externas."""
import argparse
import hashlib
import json
import time
from pathlib import Path
from urllib.request import Request, urlopen
from urllib.parse import urlencode
from datetime import datetime, timezone


class Api:
    def __init__(self,base):self.base=base.rstrip('/')
    def call(self,path,method='GET'):
        with urlopen(Request(self.base+path,method=method),timeout=180) as r:return json.load(r)
    def job(self,path):
        created=self.call(path,'POST');ident=created['tarea_id'];previous=None;deadline=time.monotonic()+7200
        while time.monotonic()<deadline:
            job=self.call('/api/datos/tareas/'+str(ident))
            if job.get('mensaje')!=previous:
                print(f"Tarea {ident}: {job['estado']} · {job.get('mensaje','')}",flush=True);previous=job.get('mensaje')
            if job['estado'] not in ('EN_COLA','EN_PROCESO'):return job
            time.sleep(2)
        raise TimeoutError('Tarea pendiente después de dos horas; consultar su estado en la API. No se canceló.')


def selected(api,ids):
    projects=api.call('/api/datos/proyectos')
    if ids:
        wanted=set(ids);projects=[p for p in projects if p['expediente_id'] in wanted]
        if {p['expediente_id'] for p in projects}!=wanted:raise ValueError('Hay proyectos no incorporados')
    return projects


def save(path,data):
    path=Path(path);path.parent.mkdir(parents=True,exist_ok=True)
    path.write_text(json.dumps(data,ensure_ascii=False,indent=2),encoding='utf8')


def download(api,args):
    projects=selected(api,args.proyectos);jobs=[];attempted=0;seen=set();paused=False
    while attempted<args.max_documentos:
        advanced=False
        for project in projects:
            if attempted>=args.max_documentos:break
            ident=project['expediente_id'];docs=api.call('/api/datos/proyectos/'+ident)['documentos']
            waits=[f['host'] for f in api.call('/api/datos/fuentes') if f['en_espera']]
            states=('PENDIENTE','ERROR','ESPERANDO_FUENTE') if args.reintentar_errores else ('PENDIENTE',)
            pending=[d for d in docs if d['id'] not in seen and d['estado'] in states and not any(d['url'].startswith('https://'+h+'/') for h in waits) and (args.fuente=='TODAS' or (d['url'].startswith('https://snifa.sma.gob.cl/'))==(args.fuente=='SNIFA'))]
            if not pending:continue
            budget=min(40,args.max_documentos-attempted,len(pending))
            job=api.job(f'/api/datos/proyectos/{ident}/descargar?'+urlencode({'documentos':budget,'fuente':args.fuente}))
            jobs.append(job);n=(job.get('resultado') or {}).get('intentados',budget);attempted+=n;advanced|=n>0
            seen.update((job.get('resultado') or {}).get('documentos_intentados',[d['id'] for d in pending[:budget]]))
            save(args.informe,{'operacion':'descargar','intentos':attempted,'tareas':jobs,'llm_conectada':False})
            if job['estado']=='ERROR':raise RuntimeError(job['mensaje'])
            if (job.get('resultado') or {}).get('espera_fuente'):paused=True;break
        # Los errores tienen prioridad estable en el servidor: una sola pasada evita repetirlos en bucle.
        if not advanced or paused or args.reintentar_errores:break
    result={'operacion':'descargar','intentos':attempted,'estado_final':api.call('/api/datos/resumen'),'tareas':jobs,'llm_conectada':False}
    save(args.informe,result);print(json.dumps({k:v for k,v in result.items() if k!='tareas'},ensure_ascii=False))


def complete(api,args):
    jobs=[];count=0
    for project in selected(api,args.proyectos):
        docs=api.call('/api/datos/proyectos/'+project['expediente_id'])['documentos']
        for doc in docs:
            if count>=args.max_pdf:break
            if doc.get('formato')!='PDF' or doc['tipo'] not in args.tipos or doc['estado']=='EXCLUIDO_NAVEGACION':continue
            if doc.get('metadatos',{}).get('relacion_expediente')=='NO_VERIFICADA':continue
            count+=1;print(f"Preparando PDF {doc['id']}: {doc['titulo']}",flush=True)
            job=api.job(f"/api/datos/documentos/{doc['id']}/preparar-completo");jobs.append(job)
            save(args.informe,{'operacion':'completar','documentos_intentados':count,'tareas':jobs,'llm_conectada':False})
    result={'operacion':'completar','documentos_intentados':count,'errores':sum(j['estado']=='ERROR' for j in jobs),'tareas':jobs,'llm_conectada':False}
    save(args.informe,result);print(json.dumps({k:v for k,v in result.items() if k!='tareas'},ensure_ascii=False))


def main():
    parser=argparse.ArgumentParser(description=__doc__);parser.add_argument('--api',default='http://127.0.0.1:8081')
    sub=parser.add_subparsers(dest='command',required=True)
    for name in ('descargar','completar'):
        p=sub.add_parser(name);p.add_argument('--proyectos',nargs='*');p.add_argument('--informe',default=f'output/operaciones/{name}.json')
        if name=='descargar':p.add_argument('--max-documentos',type=int,default=500);p.add_argument('--fuente',choices=['SEIA','SNIFA','TODAS'],default='SEIA');p.add_argument('--reintentar-errores',action='store_true')
        else:p.add_argument('--max-pdf',type=int,default=30);p.add_argument('--tipos',nargs='+',default=['RCA','ICE','PAS','CERTIFICADO_PAS'])
    sub.add_parser('matrices')
    p=sub.add_parser('exportar');p.add_argument('--salida',required=True)
    p=sub.add_parser('verificar');p.add_argument('carpeta')
    args=parser.parse_args();api=Api(args.api)
    if args.command=='descargar':
        if not 1<=args.max_documentos<=5000:parser.error('Usa de 1 a 5000 descargas por ejecución')
        download(api,args)
    elif args.command=='completar':
        if not 1<=args.max_pdf<=1000:parser.error('Usa de 1 a 1000 PDF por ejecución')
        complete(api,args)
    elif args.command=='matrices':print(json.dumps(api.job('/api/datos/matrices/preparar'),ensure_ascii=False))
    else:
        from paquete_datos import exportar,verificar
        print(json.dumps(exportar(api,Path(args.salida)) if args.command=='exportar' else verificar(Path(args.carpeta)),ensure_ascii=False))


if __name__=='__main__':main()

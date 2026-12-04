"""Valida las exportaciones y originales por la API local. Solo biblioteca estándar."""
import hashlib
import json
from pathlib import Path
from urllib.request import urlopen

BASE='http://127.0.0.1:8080'
OUT=Path('output/preparacion')


def get(path, binary=False):
    with urlopen(BASE+path,timeout=120) as response:
        data=response.read()
        return data if binary else json.loads(data)


def save(name,data):
    (OUT/name).write_text(json.dumps(data,ensure_ascii=False,indent=2),encoding='utf-8')


def cite(text,chunk,key='sha256_texto'):
    raw=text.encode('utf-16-le')
    assert raw[chunk['offset_inicio']*2:chunk['offset_fin']*2].decode('utf-16-le')==chunk.get('texto',chunk.get('cita'))
    assert hashlib.sha256(chunk.get('texto',chunk.get('cita')).encode()).hexdigest()==chunk[key]


def verify_pdf(data):
    pages=data['paginas'];blocks={b['id']:b['texto'] for p in pages for b in p['bloques']}
    assert len(pages)==data['hasta']-data['desde']+1
    assert data['cobertura_completa']==(data['desde']==1 and data['hasta']==data['total_paginas_pdf'])
    for page in pages:
        assert hashlib.sha256(page['texto_nativo_original'].encode()).hexdigest()==page['sha256_texto_nativo']
        for block in page['bloques']:
            assert hashlib.sha256(block['texto'].encode()).hexdigest()==block['sha256_texto']
    for chunk in data['fragmentos']:
        assert chunk['offset_fin']-chunk['offset_inicio']<=1600
        cite(blocks[chunk['bloque_id']],chunk)
    return blocks


def main():
    OUT.mkdir(parents=True,exist_ok=True)
    projects=get('/api/datos/proyectos');metrics=[];originals=0;mentions=0;html_chunks=0
    for project in projects:
        print('Verificando expediente '+project['expediente_id'],flush=True)
        ident=project['expediente_id'];data=get(f'/api/datos/proyectos/{ident}/exportar-json')
        assert not data['calidad']['validado_para_llm'] and not data['llm_conectada']
        versions={str(v['id']):v for v in data['versiones_documentos']}
        texts={str(p['id']):verify_pdf(p['resultado']) for p in data['preparaciones_pdf']}
        for v in versions.values():
            raw=get(v['descarga_original'],True)
            assert hashlib.sha256(raw).hexdigest()==v['sha256'];assert len(raw)==v['bytes'];originals+=1
        for e in data['evidencias_pas']:
            if e['bloque_id']=='html.texto':source=versions[str(e['version_id'])]['texto']
            else:
                _,prep,block=e['bloque_id'].split(':',2);source=texts[prep][block]
            cite(source,e,'sha256_cita');assert e['estado']=='NO_DETERMINADO' and not e['validado_humano'];mentions+=1
        for chunk in data['fragmentos_html']:
            cite(versions[str(chunk['version_id'])]['texto'],chunk);assert chunk['offset_fin']-chunk['offset_inicio']<=1600;html_chunks+=1
        assert not {v['documento_id'] for v in versions.values()}.intersection(e['id'] for e in data['exclusiones'])
        save(f'expediente-{ident}.json',data)
        metrics.append({'expediente_id':ident,'nombre':project['nombre'],'estado_sea':project['atributos'].get('ESTADO_EVALUACION'),'enlaces_utiles':len(data['documentos']),'versiones_descargadas':len(versions),'menciones_pas':len(data['evidencias_pas']),'cobertura_completa':False})
    preps=get('/api/datos/preparaciones');totals={'paginas':0,'tablas':0,'fragmentos':0,'paginas_ocr':0,'paginas_columnas':0}
    for prep in preps:
        data=get(f"/api/datos/preparaciones/{prep['id']}/exportar-json");verify_pdf(data)
        for key in totals:totals[key]+=data['resumen'][key]
        if prep['origen_tipo']=='CATALOGO':save(f"catalogo-version-{prep['origen_id']}-paginas-{data['desde']}-{data['hasta']}.json",data)
    save('tareas.json',get('/api/datos/tareas'))
    summary={'proyectos':len(projects),'versiones_originales_verificadas':originals,'menciones_pas_verificadas':mentions,'fragmentos_html_verificados':html_chunks,'preparaciones_pdf':len(preps),**totals,'integridad_hashes_offsets_y_origen':True,'validacion_semantica_visual_completa':False,'llm_conectada':False,'embeddings_generados':False,'estado_api':get('/api/datos/resumen'),'detalle_proyectos':metrics}
    save('resumen-validacion.json',summary)
    print(json.dumps({k:v for k,v in summary.items() if k not in ('detalle_proyectos','estado_api')},ensure_ascii=False))


if __name__=='__main__':main()

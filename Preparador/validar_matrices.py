"""Contrasta matrices con los textos originales de proyecto y páginas de guías. Sin LLM."""
import json
import hashlib
from pathlib import Path
from urllib.request import urlopen

BASE='http://127.0.0.1:8080'
OUT=Path('output/matrices')


def get(path):
    with urlopen(BASE+path,timeout=120) as response:return json.load(response)


def save(name,data):
    (OUT/name).write_text(json.dumps(data,ensure_ascii=False,indent=2),encoding='utf8')


def verify(text,row,quote_key='texto',hash_key='sha256_texto'):
    raw=text.encode('utf-16-le');quote=row[quote_key]
    assert raw[row['offset_inicio']*2:row['offset_fin']*2].decode('utf-16-le')==quote
    assert hashlib.sha256(quote.encode()).hexdigest()==row[hash_key]


def main():
    OUT.mkdir(parents=True,exist_ok=True)
    entries=get('/api/datos/guias-pas');sections=0;guide_sources={};all_guides=[]
    for entry in entries:
        guide=get(f"/api/datos/guias-pas/{entry['id']}")
        source=get(f"/api/guias/preparacion/documentos/{guide['tipo_documento']}/{guide['id_documento']}/exportar-json")
        pages={p['pagina_pdf']:p['texto_limpio'] for p in source['paginas']}
        for section in guide['secciones']:
            assert section['validacion_tecnica'] is False
            for fragment in section['fragmentos']:verify(pages[fragment['pagina_pdf']],fragment)
        assert any(s['categoria']=='CONTENIDOS_TECNICOS_FORMALES' for s in guide['secciones'])
        sections+=len(guide['secciones']);guide_sources[entry['id']]=guide;all_guides.append(guide)
    projects=get('/api/datos/proyectos');results=[];rows=0;citations=0;links=0;unlinked=[]
    for project in projects:
        ident=project['expediente_id'];matrix=get(f'/api/datos/proyectos/{ident}/matriz-permisos')
        assert matrix['actualizacion_pendiente'] is False and matrix['llm_conectada'] is False
        assert matrix['calidad']['validado_para_llm'] is False
        source=get(f'/api/datos/proyectos/{ident}/exportar-json');html={str(v['id']):v['texto'] for v in source['versiones_documentos']}
        pdf={str(p['id']):{b['id']:b['texto'] for page in p['resultado']['paginas'] for b in page['bloques']} for p in source['preparaciones_pdf']}
        for row in matrix['permisos']:
            assert row['estado_permiso']=='NO_DETERMINADO' and row['validacion_tecnica'] is False
            for e in row['evidencias']:
                if e['bloque_id']=='html.texto':text=html[str(e['version_id'])]
                else:
                    _,prep,block=e['bloque_id'].split(':',2);text=pdf[prep][block]
                verify(text,e,'cita','sha256_cita');citations+=1
            for reference in row['guias_referencia']:
                assert reference['guia']['articulo']==row['articulo']
                assert reference['guia_pas_id'] in guide_sources
                if row['reglamento_en_citas'].startswith('DS 95'):raise AssertionError('No asociar automáticamente DS95 con guías DS40')
                links+=1
            if not row['guias_referencia']:unlinked.append({'expediente_id':ident,'articulo':row['articulo'],'reglamento':row['reglamento_en_citas']})
        rows+=len(matrix['permisos']);save(f'matriz-{ident}.json',matrix)
        results.append({'expediente_id':ident,'nombre':project['nombre'],'filas':len(matrix['permisos']),'evidencias':sum(len(r['evidencias']) for r in matrix['permisos'])})
    save('guias-pas-secciones.json',all_guides)
    summary={'proyectos':len(projects),'relaciones_proyecto_pas':rows,'evidencias_con_citas_verificadas':citations,'referencias_a_guias':links,'guias_pas':len(entries),'secciones_literales':sections,'citas_y_offsets_verificados':True,'validacion_tecnica':False,'llm_conectada':False,'sin_guia_en_catalogo':unlinked,'detalle':results}
    save('resumen-validacion.json',summary)
    print(json.dumps(summary,ensure_ascii=False))


if __name__=='__main__':main()

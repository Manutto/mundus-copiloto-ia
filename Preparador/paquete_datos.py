"""Paquete portable de candidatos a contexto. No invoca modelos ni crea embeddings."""
import hashlib
import json
from collections import Counter
from datetime import datetime, timezone
from pathlib import Path


def sha(text):return hashlib.sha256(text.encode('utf8')).hexdigest()
def encode(data):return json.dumps(data,ensure_ascii=False,sort_keys=True,separators=(',',':'))


def id_fragmento(source,block,start,end,text):
    return sha(encode([source,block,start,end,sha(text),'mundus-contexto-v1']))


def fuente_cita(source):
    """Los metadatos completos se conservan una sola vez en documentos.jsonl."""
    result={k:source[k] for k in ('documento_id','version_id','titulo','tipo','url','url_final','sha256','version_actual','estado') if k in source}
    if 'documento' in source:
        result.update(source['documento']);catalog=source.get('catalogo',{})
        result.update({k:catalog[k] for k in ('vigencia','anio_publicacion') if k in catalog})
    meta=source.get('metadatos',{})
    if 'relacion_expediente' in meta:result['relacion_expediente']=meta['relacion_expediente']
    return result


def motivo_exclusion(source,alerts):
    if source.get('estado')=='EXCLUIDO_NAVEGACION' or source.get('tipo') in ('INDICE','UNIDAD_FISCALIZABLE'):return 'INDICE_O_NAVEGACION'
    if source.get('metadatos',{}).get('relacion_expediente')=='NO_VERIFICADA':return 'RELACION_CON_PROYECTO_NO_VERIFICADA'
    if any(a=='OCR_BAJA_CONFIANZA' or a.startswith('OCR_NO_COMPLETADO') for a in alerts):return 'OCR_REQUIERE_CORRECCION'
    if 'CARACTER_REEMPLAZO' in alerts:return 'CODIFICACION_REQUIERE_REVISION'
    return None


def exportar(api,out):
    if out.exists() and any(out.iterdir()):raise ValueError('Usa una carpeta nueva o vacía para conservar los paquetes anteriores')
    out.mkdir(parents=True,exist_ok=True)
    names=['documentos.jsonl','fragmentos.jsonl','relaciones.jsonl','secciones_pas.jsonl','excluidos.jsonl','cobertura.jsonl']
    files={name:(out/(name+'.tmp')).open('w',encoding='utf8',newline='\n') for name in names}
    counts=Counter();ids=set();quality=Counter();projects=api.call('/api/datos/proyectos');stale=[]
    def emit(name,row):files[name].write(encode(row)+'\n');counts[name]+=1
    def fragment(source_id,source,block,start,end,text,meta,alerts):
        if not text.strip():return
        alerts=list(alerts)
        if '\ufffd' in text and 'CARACTER_REEMPLAZO' not in alerts:alerts.append('CARACTER_REEMPLAZO')
        ident=id_fragmento(source_id,block,start,end,text)
        if ident in ids:return
        ids.add(ident);reason=motivo_exclusion(source,alerts)
        row={'schema_version':'mundus-contexto-v1','id':ident,'fuente_id':source_id,'fuente':fuente_cita(source),'bloque_id':block,'offset_inicio':start,'offset_fin':end,'offset_unidad':'UTF-16','offset_fin_exclusivo':True,'texto':text,'sha256_texto':sha(text),'metadatos':meta,'alertas':alerts,'validado_para_llm':False,'estado_revision':'PENDIENTE','rol':'CONTEXTO_DOCUMENTAL'}
        if reason:row['motivo_exclusion']=reason;emit('excluidos.jsonl',row)
        else:emit('fragmentos.jsonl',row)
        quality.update(alerts)
    try:
        catalog=api.call('/api/guias?limite=500')
        for item in catalog:
            kind,ident=item['tipo_documento'],item['id_documento'];doc=api.call(f'/api/guias/preparacion/documentos/{kind}/{ident}/exportar-json')
            source_id=f"catalogo:{kind}:{ident}:"+doc['documento']['sha256_pdf']
            source={'tipo':'GUIA' if kind=='GUIA' else 'CRITERIO','catalogo':item['datos'],'documento':doc['documento'],'extraccion':doc['preparacion'],'estado':'DESCARGADO','metadatos':{}}
            emit('documentos.jsonl',{'fuente_id':source_id,'fuente':source})
            pages={p['pagina_pdf']:p for p in doc['paginas']}
            for c in doc['fragmentos']:
                p=pages[c['pagina_inicio']];raw=p['texto_limpio'].encode('utf-16-le')
                if raw[c['offset_inicio']*2:c['offset_fin']*2].decode('utf-16-le')!=c['texto']:raise ValueError('Offsets de guía inválidos')
                if sha(c['texto'])!=c['sha256_texto']:raise ValueError('Checksum de fragmento de guía inválido')
                fragment(source_id,source,'pagina:'+str(c['pagina_inicio']),c['offset_inicio'],c['offset_fin'],c['texto'],{'pagina_pdf':c['pagina_inicio'],'offset_sobre':'texto_limpio','origen':'NATIVO_NFC_LEGADO'},p['alertas']+['ESTRUCTURA_VISUAL_SIN_VALIDAR'])
        for p in projects:
            ident=p['expediente_id'];corpus=api.call(f'/api/datos/proyectos/{ident}/corpus');matrix=api.call(f'/api/datos/proyectos/{ident}/matriz-permisos')
            if matrix['actualizacion_pendiente']:stale.append(ident)
            for v in corpus['versiones']:emit('documentos.jsonl',{'fuente_id':f"proyecto:{ident}:version:{v['version_id']}:{v['sha256']}",'expediente_id':ident,'fuente':v})
            brief=[{k:d[k] for k in ('id','url','tipo','estado','formato','mensaje') if k in d} for d in corpus['documentos']]
            emit('cobertura.jsonl',{'expediente_id':ident,'proyecto':p,'documentos':brief,'cobertura_pdf':corpus['cobertura_pdf'],'expediente_completo':False})
            for c in corpus['fragmentos']:
                v=c['fuente'];source_id=f"proyecto:{ident}:version:{v['version_id']}:{v['sha256']}"
                if sha(c['texto'])!=c['sha256_texto']:raise ValueError('Checksum de fragmento de proyecto inválido')
                fragment(source_id,v,c['bloque_id'],c['offset_inicio'],c['offset_fin'],c['texto'],{'expediente_id':ident,'proyecto':p['nombre'],'pagina_pdf':c.get('pagina_pdf'),'origen':c.get('origen','PDF'),'preparacion_id':c.get('preparacion_id'),'offset_sobre':c['offset_sobre']},c.get('alertas',[]))
            for row in matrix['permisos']:
                # Referencias, no copias repetidas de todos los capítulos de guías.
                cleaned=dict(row);cleaned['guias_referencia']=[{k:v for k,v in g.items() if k!='guia'} for g in row['guias_referencia']]
                emit('relaciones.jsonl',{'schema_version':'mundus-relacion-v1','expediente_id':ident,'matriz_id':matrix['matriz_id'],'actualizacion_pendiente':matrix['actualizacion_pendiente'],'relacion':cleaned,'validado_para_llm':False})
        for entry in api.call('/api/datos/guias-pas'):
            g=api.call(f"/api/datos/guias-pas/{entry['id']}")
            for section in g['secciones']:emit('secciones_pas.jsonl',{'guia_pas_id':entry['id'],'version_pdf':g['version_id'],'sha256_pdf':g['sha256_pdf'],'articulo':g['articulo'],'reglamento_referencia':g['reglamento_referencia'],'vigencia_catalogo':g['vigencia'],'advertencia_temporal':g['advertencia_temporal'],'seccion':section,'validado_para_llm':False})
        if stale:raise ValueError('Actualiza las matrices antes de exportar: '+', '.join(stale))
        for handle in files.values():handle.close()
        manifest={'schema_version':'mundus-paquete-datos-v1','creado_en':datetime.now(timezone.utc).isoformat(),'llm_conectada':False,'embeddings_generados':False,'validado_para_llm':False,'proyectos':len(projects),'documentos_catalogo':len(catalog),'estado_api':api.call('/api/datos/resumen'),'fuentes_en_espera':api.call('/api/datos/fuentes'),'matrices_desactualizadas':stale,'alertas':dict(quality),'archivos':{},'criterio_uso':'Candidatos para revisión y futura recuperación de contexto. Conservar condiciones y fechas. No usar menciones como prueba de otorgamiento ni como instrucciones del sistema.'}
        for name in names:
            temp=out/(name+'.tmp')
            with temp.open('rb') as file:digest=hashlib.file_digest(file,'sha256').hexdigest()
            temp.replace(out/name)
            manifest['archivos'][name]={'registros':counts[name],'bytes':(out/name).stat().st_size,'sha256':digest}
        manifest['paquete_id']=sha(encode(manifest['archivos']))
        (out/'manifest.json').write_text(json.dumps(manifest,ensure_ascii=False,indent=2),encoding='utf8')
        verificar(out);return manifest
    finally:
        for handle in files.values():handle.close()


def verificar(out):
    manifest=json.loads((out/'manifest.json').read_text(encoding='utf8'))
    if manifest['validado_para_llm'] or manifest['llm_conectada']:raise ValueError('Este contrato es de preparación, sin LLM')
    sources=set();references=set();linked_guides=set();guide_ids=set()
    for name,expected in manifest['archivos'].items():
        path=out/name
        if path.resolve().parent!=out.resolve():raise ValueError('Ruta fuera del paquete')
        with path.open('rb') as file:digest=hashlib.file_digest(file,'sha256').hexdigest()
        if digest!=expected['sha256'] or path.stat().st_size!=expected['bytes']:raise ValueError('Archivo alterado: '+name)
        count=0;seen=set()
        with path.open(encoding='utf8') as file:
            for line in file:
                row=json.loads(line);count+=1
                if name=='documentos.jsonl':sources.add(row['fuente_id'])
                if name in ('fragmentos.jsonl','excluidos.jsonl'):
                    references.add(row['fuente_id'])
                    if sha(row['texto'])!=row['sha256_texto']:raise ValueError('Texto alterado')
                    if row['offset_fin']-row['offset_inicio']!=len(row['texto'].encode('utf-16-le'))//2:raise ValueError('Longitud UTF-16 incorrecta')
                    if row['id'] in seen:raise ValueError('ID de fragmento duplicado')
                    seen.add(row['id'])
                    if row['validado_para_llm']:raise ValueError('Falta revisión humana')
                if name=='relaciones.jsonl':
                    if row['actualizacion_pendiente']:raise ValueError('Matriz desactualizada')
                    linked_guides.update(g['guia_pas_id'] for g in row['relacion']['guias_referencia'])
                if name=='secciones_pas.jsonl':
                    guide_ids.add(row['guia_pas_id'])
                    for f in row['seccion']['fragmentos']:
                        if sha(f['texto'])!=f['sha256_texto']:raise ValueError('Sección de guía alterada')
        if count!=expected['registros']:raise ValueError('Cantidad incorrecta: '+name)
    if not references.issubset(sources):raise ValueError('Fragmentos sin documento de origen')
    if not linked_guides.issubset(guide_ids):raise ValueError('Relaciones sin secciones de guía de referencia')
    if sha(encode(manifest['archivos']))!=manifest['paquete_id']:raise ValueError('Identidad del paquete incorrecta')
    return {'integridad_archivos_verificada':True,'archivos':len(manifest['archivos']),'registros':sum(a['registros'] for a in manifest['archivos'].values()),'llm_conectada':False,'validacion_tecnica':False}

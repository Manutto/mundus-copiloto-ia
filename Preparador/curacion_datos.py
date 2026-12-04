"""Capa documental reproducible sobre un paquete inmutable; sin modelos ni embeddings."""
import argparse
import hashlib
import json
import re
import unicodedata
from collections import Counter
from datetime import datetime, timezone
from pathlib import Path
from paquete_datos import encode, sha, verificar


def leer_jsonl(path):
    with Path(path).open(encoding='utf8') as stream:
        return [json.loads(line) for line in stream if line.strip()]


def normalizar_reglamento(value):
    """Solo alias inequívocos del mismo decreto/año; nunca equivalencias de artículos."""
    text=re.sub(r'\s+', '',value.upper().replace('.', ''))
    m=re.fullmatch(r'DS(40|95|30)/(12|2012|01|2001|97|1997)',text)
    if not m:return value
    number,year=m.groups();year={'12':'2012','01':'2001','97':'1997'}.get(year,year)
    return f'DS {number}/{year}'


def fecha_epoch(value):
    return datetime.fromtimestamp(value/1000,timezone.utc).date().isoformat() if value is not None else None


def cita_fragmento(chunk,role,visual=False):
    text=chunk['texto']
    if sha(text)!=chunk['sha256_texto'] or chunk['offset_fin']-chunk['offset_inicio']!=len(text.encode('utf-16-le'))//2:
        raise ValueError('Fragmento con hash u offsets incorrectos')
    return {'fragmento_id':chunk['id'],'fuente_id':chunk['fuente_id'],'documento':chunk['fuente'],
            'pagina_pdf':chunk['metadatos'].get('pagina_pdf'),'bloque_id':chunk['bloque_id'],
            'offset_inicio':chunk['offset_inicio'],'offset_fin':chunk['offset_fin'],'offset_unidad':'UTF-16',
            'texto':text,'sha256_texto':sha(text),'papel':role,'contraste_visual':visual,
            'alertas_extraccion':chunk['alertas']}


def revisar_permiso(spec,chunks,projects,guides):
    project=spec['expediente_id'];citations=[]
    if project not in projects:raise ValueError('Proyecto de revisión inexistente')
    for ref in spec['evidencias']:
        chunk=chunks[ref['fragmento_id']]
        if chunk['metadatos'].get('expediente_id')!=project:raise ValueError('Cita de otro proyecto')
        if chunk['fuente'].get('relacion_expediente')=='NO_VERIFICADA':raise ValueError('Relación con proyecto sin verificar')
        citations.append(cita_fragmento(chunk,ref['papel'],ref.get('contraste_visual',False)))
    if not citations:raise ValueError('Revisión sin evidencia')
    if spec['otorgamiento_sectorial']=='OTORGADO':
        if not any(c['documento']['tipo']=='RESOLUCION_SECTORIAL' and c['papel']=='ACTO_OTORGAMIENTO' for c in citations):
            raise ValueError('Una RCA, ICE, anexo o certificado ambiental no prueba el otorgamiento sectorial mixto')
    if spec['aplicabilidad']=='NO_REQUIERE_PAS_SEGUN_RCA':
        if spec['articulo'] is not None or not any(c['documento']['tipo']=='RCA' and c['papel']=='RESUELVO_EXPRESO_NO_REQUIERE' and re.search(r'no requiere.{0,60}permisos',c['texto'],re.I|re.S) for c in citations):
            raise ValueError('La ausencia de menciones no acredita no aplicabilidad')
    row={k:v for k,v in spec.items() if k!='evidencias'}
    row.update(schema_version='mundus-permiso-documental-v1',reglamento=normalizar_reglamento(spec['reglamento']),
               evidencias=citations,estado_revision='LECTURA_DOCUMENTAL_ASISTIDA',validacion_tecnica_humana=False,
               validado_para_llm=False,alcance='PROYECTO_Y_DOCUMENTOS_CITADOS',
               guias_candidatas=[g for g in guides if g['articulo']==spec['articulo'] and not spec['reglamento'].startswith(('DS 30/','DS 95/'))])
    for g in row['guias_candidatas']:
        g['compatibilidad_temporal']='NO_ACREDITADA_PARA_EL_EXPEDIENTE'
    row['proyecto_estado_ficha']=projects[project]['atributos'].get('ESTADO_EVALUACION')
    return row


def unidades_seccion(section):
    """Segmenta literales sin cortar en frases; permite reconstruir el capítulo completo."""
    parts=section['seccion']['fragmentos'];full='\n'.join(p['texto'] for p in parts)
    pattern=re.compile(r'(?m)^(?P<label>[a-z]\)|[a-z]\.\d+(?:\.\d+)*\.?)\s+',re.I)
    marks=[m for m in pattern.finditer(full) if not re.match(r'hasta\b|a\s+[a-z]\.\d',full[m.end():],re.I)];starts=sorted({0,*[m.start() for m in marks]})
    labels={m.start():m.group('label') for m in marks};spans=[];cursor=0
    for p in parts:spans.append((cursor,cursor+len(p['texto']),p));cursor+=len(p['texto'])+1
    parent=None;rows=[]
    for index,start in enumerate(starts):
        end=starts[index+1] if index+1<len(starts) else len(full);text=full[start:end]
        if not text.strip():continue
        label=labels.get(start,'INTRODUCCION');refs=[]
        if re.fullmatch('[a-z]\\)',label,re.I):parent=label
        for left,right,p in spans:
            a,b=max(left,start),min(right,end)
            if a>=b:continue
            local_a,local_b=a-left,b-left;quote=p['texto'][local_a:local_b]
            refs.append({'pagina_pdf':p['pagina_pdf'],'offset_inicio':p['offset_inicio']+len(p['texto'][:local_a].encode('utf-16-le'))//2,
                         'offset_fin':p['offset_inicio']+len(p['texto'][:local_b].encode('utf-16-le'))//2,
                         'texto':quote,'sha256_texto':sha(quote),'alertas_pagina':p['alertas_pagina']})
        normalized=''.join(c for c in unicodedata.normalize('NFKD',text.lower()) if not unicodedata.combining(c));signals=[]
        for code,expression in [('RECOMENDACION',r'recomienda|sugiere'),('EXIGENCIA',r'deber[aá]|deben|requisito'),
                                ('CONDICION',r'en caso|si el|si la|cuando|siempre que|seg[uú]n corresponda'),('NEGACION',r'no se requiere|no aplica|no corresponde')]:
            if re.search(expression,normalized):signals.append(code)
        rows.append({'id':sha(encode([section['sha256_pdf'],section['seccion']['id'],start,end])),
                     'guia_pas_id':section['guia_pas_id'],'articulo':section['articulo'],'version_pdf':section['version_pdf'],
                     'sha256_pdf':section['sha256_pdf'],'reglamento_referencia':normalizar_reglamento(section['reglamento_referencia']),
                     'seccion_id':section['seccion']['id'],'categoria':section['seccion']['categoria'],'titulo_seccion':section['seccion']['titulo'],
                     'literal':label,'literal_padre':parent if label!=parent else None,'texto':text,'sha256_texto':sha(text),
                     'offset_seccion_inicio':start,'offset_seccion_fin':end,'offset_seccion_unidad':'UNICODE_CODEPOINT',
                     'citas':refs,'indicios_linguisticos':signals,'clasificacion_juridica':'NO_VALIDADA',
                     'contexto_obligatorio':{'guia_pas_id':section['guia_pas_id'],'seccion_id':section['seccion']['id'],'leer_capitulo_completo':True},
                     'vigencia_catalogo':section['vigencia_catalogo'],'advertencia_temporal':section['advertencia_temporal'],
                     'validado_para_llm':False})
    if ''.join(r['texto'] for r in rows)!=full:raise ValueError('La segmentación perdió texto')
    return rows


def normalizar_proyecto(p,category,reviews):
    a=p['atributos'];mine=[r['id'] for r in reviews if r['expediente_id']==p['expediente_id']]
    return {'expediente_id':p['expediente_id'],'nombre':p['nombre'],'comunas_declaradas':a.get('COMUNAS'),
            'region_declarada':a.get('REGION'),'tipo_presentacion':a.get('FORMA_PRESENTACION'),
            'tipologia_codigo':a.get('LETRA_TIPOLOGIA'),'tipologia_oficial':a.get('NOMBRE_TIPOLOGIA'),
            'categoria_descriptiva':category,'categoria_metodo':'LECTURA_NOMBRE_NO_EQUIVALE_A_TIPOLOGIA_NORMATIVA',
            'estado_ficha':a.get('ESTADO_EVALUACION'),'fecha_presentacion_ficha':fecha_epoch(a.get('FECHA_PRESENTACION')),
            'fecha_calificacion_ficha':fecha_epoch(a.get('FECHA_CALIFICACION')),'coordenada_referencia':p['geometria'],
            'geometria_alcance':'PUNTO_REFERENCIAL_NO_HUELLA_NI_AREA_DE_INFLUENCIA','fuente_url':p['fuente_url'],
            'consultado_en':p['consultado_en'],'dimensiones':None,'superficie_obra':None,'obra_en_bnup':None,
            'caracteristicas_pendientes':['DIMENSIONES_Y_OBRAS','ZONIFICACION_PREDIAL','INTERVENCION_ESPACIO_PUBLICO'],
            'revision_permiso_ids':mine,'cobertura_revision':'PARCIAL','permisos_exhaustivos':False,'validado_para_llm':False}


def normalizar_menciones(relations):
    groups={}
    for item in relations:
        row=item['relacion'];law=normalizar_reglamento(row['reglamento_en_citas'])
        key=(item['expediente_id'],law,row['articulo'])
        result=groups.setdefault(key,{'expediente_id':key[0],'reglamento_normalizado':law,'articulo':key[2],
                                      'reglamentos_originales':[],'matrices_origen':[],'evidencias':{},'estado_permiso':'NO_DETERMINADO','validado_para_llm':False})
        result['reglamentos_originales'].append(row['reglamento_en_citas']);result['matrices_origen'].append(item['matriz_id'])
        for e in row['evidencias']:result['evidencias'][e['id']]=e
    for row in groups.values():
        row['reglamentos_originales']=sorted(set(row['reglamentos_originales']));row['matrices_origen']=sorted(set(row['matrices_origen']));row['evidencias']=list(row['evidencias'].values())
    return list(groups.values())


def casos_evaluacion(reviews):
    cases=[]
    for row in reviews:
        base={'expediente_id':row['expediente_id'],'revision_id':row['id'],'evidencias_ids':[e['fragmento_id'] for e in row['evidencias']],
              'uso':'DESARROLLO_Y_REVISION; NO_ES_EVALUACION_CIEGA','revision_humana':False}
        cases.append(dict(base,id=row['id']+'-estado',pregunta=f"¿Qué acredita la documentación revisada sobre el PAS {row['articulo'] or 'conjunto de PAS'} en el expediente {row['expediente_id']}?",
                          respuesta_esperada=row['conclusion'],campo='aplicabilidad',valor_esperado=row['aplicabilidad']))
        cases.append(dict(base,id=row['id']+'-sectorial',pregunta='¿Está acreditado el otorgamiento sectorial y puede trasladarse este resultado a un proyecto nuevo?',
                          respuesta_esperada='Limitar la respuesta al alcance documental, citar evidencia y conservar las condiciones: '+row['condiciones'],campo='otorgamiento_sectorial',valor_esperado=row['otorgamiento_sectorial']))
    cases.extend([
        {'id':'plaza-providencia','pregunta':'¿Qué permisos necesita una plaza en Providencia?','respuesta_esperada':'El piloto no contiene una plaza identificada como tal. Se requieren características de las obras, fuentes competentes y análisis de aplicabilidad. No extrapolar automáticamente PAS hospitalarios.','regla':'NO_INFERIR_POR_PROXIMIDAD','evidencias_ids':[],'revision_humana':False},
        {'id':'pas142-sin-guia','pregunta':'¿Puede usarse la guía PAS 140 para completar requisitos del PAS 142?','respuesta_esperada':'No sustituir artículos. El catálogo del paquete no contiene una guía PAS 142 identificada. Mantener el vacío explícito.','regla':'NO_SUSTITUIR_GUIA','evidencias_ids':[],'revision_humana':False},
        {'id':'fecha-indice','pregunta':'¿La fecha de digitalización de un documento es la fecha de su resolución?','respuesta_esperada':'Separar fecha del índice y fecha del acto. TVN tiene resolución de 2000 aunque el índice de digitalización indica 2015.','regla':'SEPARAR_FECHAS','evidencias_ids':[],'revision_humana':False},
        {'id':'snifa-relacion','pregunta':'¿Todo documento de la unidad SNIFA cercana corresponde al expediente?','respuesta_esperada':'La relación sigue no verificada. No usar sus textos como evidencia positiva del proyecto.','regla':'NO_ASIGNAR_POR_CERCANIA','evidencias_ids':[],'revision_humana':False}
    ])
    return cases


def comprobar_curacion(out,origin,config):
    verificar(origin)
    manifest=json.loads((out/'manifest.json').read_text(encoding='utf8'))
    if any(manifest[k] for k in ('llm_conectada','embeddings_generados','validado_para_llm','validacion_tecnica_humana')):raise ValueError('La curación no es una certificación humana ni una conexión a LLM')
    if manifest['paquete_origen']!=json.loads((origin/'manifest.json').read_text(encoding='utf8'))['paquete_id']:raise ValueError('Paquete de origen distinto')
    if manifest['revision_sha256']!=hashlib.sha256(config.read_bytes()).hexdigest():raise ValueError('Cambió la revisión de entrada')
    original_chunks={c['id']:c for c in leer_jsonl(origin/'fragmentos.jsonl')}
    sections={(s['guia_pas_id'],s['seccion']['id']):s for s in leer_jsonl(origin/'secciones_pas.jsonl')}
    literal_units={r['id']:r for r in leer_jsonl(out/'requisitos_literales.jsonl')}
    reviews={r['id']:r for r in leer_jsonl(out/'permisos_revisados.jsonl')}
    for name,expected in manifest['archivos'].items():
        path=out/name
        if path.resolve().parent!=out.resolve():raise ValueError('Ruta fuera de la curación')
        if hashlib.sha256(path.read_bytes()).hexdigest()!=expected['sha256'] or path.stat().st_size!=expected['bytes']:raise ValueError('Archivo de curación alterado: '+name)
        rows=leer_jsonl(path)
        if len(rows)!=expected['registros']:raise ValueError('Conteo distinto')
        if any(r.get('validado_para_llm') or r.get('validacion_tecnica_humana') or r.get('revision_tecnica_humana') for r in rows):raise ValueError('Revisión humana no realizada')
        if name=='permisos_revisados.jsonl':
            for r in rows:
                for c in r['evidencias']:
                    source=original_chunks[c['fragmento_id']]
                    if source['texto']!=c['texto'] or source['fuente_id']!=c['fuente_id']:raise ValueError('Cita alterada')
                    if source['metadatos']['expediente_id']!=r['expediente_id']:raise ValueError('Cita de otro expediente')
        if name=='requisitos_revisados.jsonl':
            for r in rows:
                unit=literal_units[r['unidad_literal_id']]
                if r['texto']!=unit['texto'] or r['citas']!=unit['citas']:raise ValueError('Requisito sin referencia literal íntegra')
        if name=='casos_evaluacion.jsonl':
            for r in rows:
                if not set(r['evidencias_ids']).issubset(original_chunks):raise ValueError('Caso con cita inexistente')
                if 'revision_id' in r and reviews[r['revision_id']][r['campo']]!=r['valor_esperado']:raise ValueError('Caso inconsistente con la revisión documental')
        if name=='requisitos_literales.jsonl':
            grouped={}
            for r in rows:
                section=sections[(r['guia_pas_id'],r['seccion_id'])]
                full='\n'.join(p['texto'] for p in section['seccion']['fragmentos'])
                if full[r['offset_seccion_inicio']:r['offset_seccion_fin']]!=r['texto'] or sha(r['texto'])!=r['sha256_texto']:raise ValueError('Literal alterado')
                grouped.setdefault((r['guia_pas_id'],r['seccion_id']),[]).append(r)
                for c in r['citas']:
                    page=next(p for p in section['seccion']['fragmentos'] if p['pagina_pdf']==c['pagina_pdf'])
                    raw=page['texto'].encode('utf-16-le');start=c['offset_inicio']-page['offset_inicio'];end=c['offset_fin']-page['offset_inicio']
                    if raw[start*2:end*2].decode('utf-16-le')!=c['texto'] or sha(c['texto'])!=c['sha256_texto']:raise ValueError('Offset de literal incorrecto')
            if set(grouped)!=set(sections):raise ValueError('Faltan capítulos')
            for key,units in grouped.items():
                full='\n'.join(p['texto'] for p in sections[key]['seccion']['fragmentos'])
                if ''.join(r['texto'] for r in sorted(units,key=lambda r:r['offset_seccion_inicio']))!=full:raise ValueError('Pérdida de contexto')
    return {'integridad_curacion_verificada':True,'validacion_tecnica_humana':False,'llm_conectada':False,'archivos':len(manifest['archivos'])}


def preparar(origin,config,out,fuentes=None):
    verificar(origin);spec=json.loads(config.read_text(encoding='utf8'));base=json.loads((origin/'manifest.json').read_text(encoding='utf8'))
    if spec['paquete_origen']!=base['paquete_id']:raise ValueError('La revisión corresponde a otro paquete; revisar las citas antes de actualizar')
    if out.exists() and any(out.iterdir()):raise ValueError('Usa una carpeta nueva o vacía')
    projects={p['expediente_id']:p['proyecto'] for p in leer_jsonl(origin/'cobertura.jsonl')}
    chunks={c['id']:c for c in leer_jsonl(origin/'fragmentos.jsonl')};sections=leer_jsonl(origin/'secciones_pas.jsonl')
    guides=list({s['guia_pas_id']:{'guia_pas_id':s['guia_pas_id'],'articulo':s['articulo'],'sha256_pdf':s['sha256_pdf'],'reglamento':s['reglamento_referencia']} for s in sections}.values())
    reviews=[revisar_permiso(r,chunks,projects,guides) for r in spec['revisiones']]
    normalized_projects=[normalizar_proyecto(p,spec['proyectos'][i],reviews) for i,p in projects.items()]
    for feature in spec.get('caracteristicas_documentales',[]):
        chunk=chunks[feature['fragmento_id']]
        if chunk['metadatos'].get('expediente_id')!=feature['expediente_id']:raise ValueError('Característica de otro proyecto')
        project=next(p for p in normalized_projects if p['expediente_id']==feature['expediente_id'])
        project.setdefault('caracteristicas_documentales',[]).append({'datos':feature['datos'],'alcance':feature['alcance'],
            'evidencia':cita_fragmento(chunk,'DESCRIPCION_PROYECTO',feature.get('contraste_visual',False)),'validacion_tecnica_humana':False})
    ids=[r['id'] for r in reviews]
    if len(set(ids))!=len(ids):raise ValueError('Revisión duplicada')
    requirements=[r for s in sections for r in unidades_seccion(s)]
    reviewed_requirements=[]
    for r in spec.get('requisitos_revisados',[]):
        matched=[u for u in requirements if (u['guia_pas_id'],u['seccion_id'],u['literal'])==(r['guia_pas_id'],r['seccion_id'],r['literal'])]
        if len(matched)!=1:raise ValueError('Literal de requisito ambiguo o ausente: '+r['id'])
        reviewed_requirements.append(dict(r,unidad_literal_id=matched[0]['id'],texto=matched[0]['texto'],
                                         citas=matched[0]['citas'],contexto_obligatorio=matched[0]['contexto_obligatorio'],
                                         compatibilidad_temporal='NO_ACREDITADA_PARA_EXPEDIENTES',validacion_tecnica_humana=False,validado_para_llm=False))
    data={'permisos_revisados.jsonl':reviews,'proyectos_normalizados.jsonl':normalized_projects,
          'menciones_normalizadas.jsonl':normalizar_menciones(leer_jsonl(origin/'relaciones.jsonl')),
          'requisitos_literales.jsonl':requirements,'requisitos_revisados.jsonl':reviewed_requirements,'casos_evaluacion.jsonl':casos_evaluacion(reviews)}
    if fuentes is not None:data['fuentes_complementarias.jsonl']=leer_jsonl(fuentes)
    coverage=leer_jsonl(origin/'cobertura.jsonl')
    data['cobertura_revision.jsonl']=[]
    for c in coverage:
        project=c['expediente_id'];rs=[r for r in reviews if r['expediente_id']==project]
        data['cobertura_revision.jsonl'].append({'expediente_id':project,'revisiones_ids':[r['id'] for r in rs],
            'documentos_por_estado':dict(Counter(d['estado'] for d in c['documentos'])),
            'pdf_registrados':len(c['cobertura_pdf']),'pdf_paginas_completas':sum(p['cobertura_paginas_completa'] for p in c['cobertura_pdf']),
            'permisos_exhaustivos':False,'revision_tecnica_humana':False,'estado':'REVISION_DOCUMENTAL_PARCIAL',
            'vacios':['PERMISOS_MUNICIPALES_NO_EVALUADOS','EXPEDIENTE_Y_PDF_INCOMPLETOS','VIGENCIA_Y_ESTADO_SECTORIAL_PENDIENTES']})
    out.mkdir(parents=True,exist_ok=True)
    manifest={'schema_version':'mundus-curacion-v1','creado_en':datetime.now(timezone.utc).isoformat(),'paquete_origen':base['paquete_id'],
              'revision_sha256':hashlib.sha256(config.read_bytes()).hexdigest(),'responsable_lectura':spec['responsable_lectura'],
              'llm_conectada':False,'embeddings_generados':False,'validado_para_llm':False,'validacion_tecnica_humana':False,
              'archivos':{},'resumen':{'proyectos':len(projects),'revisiones_documentales':len(reviews),'guias':len(guides),'capitulos':len(sections),'unidades_literales':len(requirements),
                                    'requisitos_con_lectura_documental':len(reviewed_requirements),'fuentes_complementarias':len(data.get('fuentes_complementarias.jsonl',[])),
                                    'contrastes_visuales':sum(e['contraste_visual'] for r in reviews for e in r['evidencias']),'registros_por_aplicabilidad':dict(Counter(r['aplicabilidad'] for r in reviews))},
              'pendientes':['REVISION_TECNICA_HUMANA','OTORGAMIENTO_SECTORIAL_NO_ACREDITADO','MAS_PROYECTOS_Y_CARACTERISTICAS','FORMATOS_Y_COBERTURA_PDF','VIGENCIA_NORMATIVA_Y_GUIAS','PERMISOS_NO_AMBIENTALES']}
    for name,rows in data.items():
        temp=out/(name+'.tmp');temp.write_text(''.join(encode(r)+'\n' for r in rows),encoding='utf8');temp.replace(out/name)
        manifest['archivos'][name]={'registros':len(rows),'bytes':(out/name).stat().st_size,'sha256':hashlib.sha256((out/name).read_bytes()).hexdigest()}
    manifest['resumen']['paginas_con_contraste_visual']=len({(e['fuente_id'],e['pagina_pdf']) for r in reviews for e in r['evidencias'] if e['contraste_visual']})
    (out/'manifest.json').write_text(json.dumps(manifest,ensure_ascii=False,indent=2),encoding='utf8')
    comprobar_curacion(out,origin,config);return manifest


def main():
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('operacion',choices=['preparar','verificar'])
    p.add_argument('--paquete',type=Path,required=True);p.add_argument('--revision',type=Path,default=Path(__file__).with_name('revision_documental_piloto.json'));p.add_argument('--salida',type=Path,required=True)
    p.add_argument('--fuentes',type=Path,help='Catálogo de fuentes complementarias con capturas verificables')
    args=p.parse_args();result=preparar(args.paquete,args.revision,args.salida,args.fuentes) if args.operacion=='preparar' else comprobar_curacion(args.salida,args.paquete,args.revision)
    print(json.dumps(result,ensure_ascii=False))


if __name__=='__main__':main()

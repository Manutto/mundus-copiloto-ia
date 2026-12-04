"""Extracción local reproducible. No utiliza LLM, embeddings ni servicios externos."""
import csv
import hashlib
import importlib.metadata
import io
import json
import re
import statistics
import subprocess
import tempfile
import unicodedata
from pathlib import Path

import pdfplumber
import pypdfium2 as pdfium

ALGORITMO = 'pdf-estructura-v4-pdfplumber-0.11.9-tesseract5'
MAX_CHUNK = 1600
OVERLAP = 180


def sha(text):
    return hashlib.sha256(text.encode('utf-8')).hexdigest()


def limpiar(text):
    return unicodedata.normalize('NFC', text).replace('\r\n', '\n').replace('\r', '\n').replace('\x00', '').strip()


def bbox(words):
    return [round(min(w['x0'] for w in words), 2), round(min(w['top'] for w in words), 2),
            round(max(w['x1'] for w in words), 2), round(max(w['bottom'] for w in words), 2)]


def centro_dentro(word, box):
    return box[0] <= (word['x0']+word['x1'])/2 <= box[2] and box[1] <= (word['top']+word['bottom'])/2 <= box[3]


def lineas(words):
    result = []
    for word in sorted(words, key=lambda w: (w['top'], w['x0'])):
        row = next((r for r in reversed(result[-3:]) if abs(r[0]['top']-word['top']) < 3), None)
        if row is None:
            result.append([word])
        else:
            row.append(word)
    return [sorted(row, key=lambda w: w['x0']) for row in result]


def detectar_columnas(words, width):
    """Gutter observado en varias líneas; conserva una sola columna si no hay evidencia."""
    rows = lineas(words)
    best = None
    for fraction in [0.40 + i*0.01 for i in range(21)]:
        cut = width*fraction
        split, crossing = 0, 0
        for row in rows:
            left = [w for w in row if w['x1'] < cut]
            right = [w for w in row if w['x0'] > cut]
            crosses = any(w['x0'] <= cut <= w['x1'] for w in row)
            crossing += crosses
            if left and right and not crosses and min(w['x0'] for w in right)-max(w['x1'] for w in left) >= width*0.022:
                split += 1
        score = split - crossing*2
        # Las columnas pueden tener líneas con alturas distintas: no exigir baselines alineadas.
        uncrossed = [r for r in rows if not any(w['x0'] <= cut <= w['x1'] for w in r)]
        left_words = [w for r in uncrossed for w in r if w['x1'] < cut]
        right_words = [w for r in uncrossed for w in r if w['x0'] > cut]
        left_lines = len(lineas(left_words))
        right_lines = len(lineas(right_words))
        gap = min((w['x0'] for w in right_words), default=cut)-max((w['x1'] for w in left_words), default=cut)
        independent = min(left_lines, right_lines) >= 6 and gap >= width*0.022
        if independent:
            score = max(score, min(left_lines, right_lines)-crossing*2)
        if (split >= 6 or independent) and crossing <= max(2, len(rows)*0.12) and (best is None or score > best[0]):
            best = (score, cut)
    return best[1] if best else None


def bloques_texto(words, width):
    if not words:
        return [], False
    cut = detectar_columnas(words, width)
    groups = [words]
    if cut:
        # Las líneas que cruzan el gutter son títulos/bandas completas: se preservan por separado.
        crossing = [r for r in lineas(words) if any(w['x0'] <= cut <= w['x1'] for w in r)]
        boundaries = sorted((min(w['top'] for w in r), max(w['bottom'] for w in r), r) for r in crossing)
        groups, last = [], float('-inf')
        used = set()
        for top, bottom, row in boundaries:
            band = [w for w in words if last <= w['top'] < top and id(w) not in used]
            groups.extend([[w for w in band if (w['x0']+w['x1'])/2 < cut],
                           [w for w in band if (w['x0']+w['x1'])/2 >= cut]])
            groups.append(row)
            used.update(id(w) for w in row)
            last = top
        band = [w for w in words if w['top'] >= last and id(w) not in used]
        groups.extend([[w for w in band if (w['x0']+w['x1'])/2 < cut],
                       [w for w in band if (w['x0']+w['x1'])/2 >= cut]])
    blocks = []
    for group in groups:
        if not group:
            continue
        rows = lineas(group)
        height = statistics.median(max(w['bottom']-w['top'] for w in row) for row in rows)
        paragraphs, current, previous = [], [], None
        for row in rows:
            top = min(w['top'] for w in row)
            if previous is not None and top-previous > max(18, height*1.8):
                paragraphs.append(current)
                current = []
            current.extend(row)
            previous = top
        if current:
            paragraphs.append(current)
        for paragraph in paragraphs:
            text = '\n'.join(' '.join(w['text'] for w in row) for row in lineas(paragraph))
            alerts = []
            if '\ufffd' in text:
                alerts.append('CARACTER_REEMPLAZO')
            formula = bool(re.search(r'[=∑√∫]', text))
            if formula:
                alerts.append('FORMULA_REQUIERE_REVISION')
            blocks.append({'tipo': 'formula_candidata' if formula else 'texto', 'bbox': bbox(paragraph),
                           'texto': limpiar(text), 'alertas': alerts,
                           'palabras': [{k: round(w[k], 2) for k in ('x0','top','x1','bottom')} | {'texto':w['text']} for w in paragraph]})
    return blocks, bool(cut)


def fragmentar(text):
    """Offsets sobre el bloque, UTF-16 como Java; no corta pares sustitutos."""
    start = 0
    utf16 = [0]
    for character in text:
        utf16.append(utf16[-1]+len(character.encode('utf-16-le'))//2)
    while start < len(text):
        while start < len(text) and text[start].isspace():
            start += 1
        if start >= len(text):
            break
        end = start
        while end < len(text) and utf16[end+1]-utf16[start] <= MAX_CHUNK:
            end += 1
        if end < len(text):
            preferred = max(text.rfind('\n', start+max(1,(end-start)//2), end), text.rfind(' ', start+max(1,(end-start)//2), end))
            if preferred > start:
                end = preferred
        trimmed = end
        while trimmed > start and text[trimmed-1].isspace():
            trimmed -= 1
        content = text[start:trimmed]
        if content:
            yield {'offset_inicio':utf16[start], 'offset_fin':utf16[trimmed], 'texto':content, 'sha256_texto':sha(content)}
        if end == len(text):
            break
        next_start = max(start+1,end-OVERLAP)
        start = next_start


def ordenar_ocr(rows, width, scale=220/72):
    """Reúne las numeraciones del margen con su línea, conservando columnas reales."""
    groups={}
    for index,row in enumerate(rows):
        value=row.get('text','').strip()
        if value:
            left,top,w,h=(float(row[k])/scale for k in ('left','top','width','height'))
            key=tuple(row[k] for k in ('block_num','par_num','line_num')) if all(k in row for k in ('block_num','par_num','line_num')) else (index,)
            groups.setdefault(key,[]).append({'text':value,'x0':left,'top':top,'x1':left+w,'bottom':top+h})
    # Las cajas de tinta de «a», «y» o superíndices tienen alturas diferentes.
    # Mantener cada línea del motor evita trasladar esas palabras a otra línea.
    lines=[]
    for words in groups.values():
        box=bbox(words)
        lines.append({'text':' '.join(w['text'] for w in sorted(words,key=lambda w:w['x0'])),
                      'x0':box[0],'top':box[1],'x1':box[2],'bottom':box[3],
                      'baseline':statistics.median(w['bottom'] for w in words)})
    used=set()
    for index,label in enumerate(lines):
        if label['x0']>=width*.25 or label['x1']-label['x0']>width*.10 or len(label['text'])>12:
            continue
        candidates=[(abs(other['baseline']-label['baseline']),j,other) for j,other in enumerate(lines)
                    if j!=index and j not in used and label['x1']<other['x0']<width*.40
                    and abs(other['baseline']-label['baseline'])<max(3,(other['bottom']-other['top'])*.45)]
        if candidates:
            _,_,target=min(candidates,key=lambda item:item[0])
            target['text']=label['text']+' '+target['text'];target['x0']=label['x0'];used.add(index)
    blocks,columns=bloques_texto([line for i,line in enumerate(lines) if i not in used],width)
    return limpiar('\n\n'.join(b['texto'] for b in blocks)),columns


def ocr_page(pdf, number):
    with tempfile.TemporaryDirectory(prefix='ocr-') as directory:
        rendered = pdf[number].render(scale=220/72)
        image = rendered.to_pil()
        file = Path(directory)/'pagina.png'
        image.save(file)
        image.close()
        rendered.close()
        result = subprocess.run(['tesseract',str(file),'stdout','-l','spa+eng','--psm','3','tsv'],
                                capture_output=True,timeout=75,check=True)
        rows = list(csv.DictReader(io.StringIO(result.stdout.decode('utf-8')),delimiter='\t'))
        lines, confidence = {}, []
        for row in rows:
            text = row.get('text','').strip()
            if not text:
                continue
            key = (row['block_num'],row['par_num'],row['line_num'])
            lines.setdefault(key,[]).append(text)
            if float(row['conf']) >= 0:
                confidence.append(float(row['conf']))
        original=limpiar('\n'.join(' '.join(v) for v in lines.values()))
        ordered,columns=ordenar_ocr(rows,float(pdf[number].get_width()))
        return ordered,round(statistics.mean(confidence),2) if confidence else 0,original,columns


def necesita_ocr(texto, imagenes, ancho, alto):
    # Un pie digital no convierte en texto el resto de una página escaneada.
    caracteres = len(re.sub(r'\s', '', texto))
    imagen_grande = any((b['bbox'][2]-b['bbox'][0])*(b['bbox'][3]-b['bbox'][1]) >= ancho*alto*.5 for b in imagenes)
    return caracteres < 40 or (imagen_grande and caracteres < 500)


def extraer(path, desde=1, hasta=5000, ocr=True):
    data = Path(path).read_bytes()
    pages, chunks = [], []
    with pdfplumber.open(io.BytesIO(data), unicode_norm='NFC') as pdf, pdfium.PdfDocument(data) as render:
        if len(pdf.pages)>5000:
            raise ValueError('El documento excede las 5000 páginas permitidas; requiere procesamiento separado.')
        if desde < 1 or desde > len(pdf.pages) or hasta < desde:
            raise ValueError('Rango de páginas inválido.')
        end_page = min(hasta,len(pdf.pages))
        for index in range(desde-1,end_page):
            p = pdf.pages[index]
            raw = p.extract_text(layout=False) or ''
            words = p.extract_words(x_tolerance=2,y_tolerance=3,keep_blank_chars=False)
            if len(words)>80000:
                raise ValueError('Página con exceso de palabras; requiere revisión aislada.')
            alerts, tables = [], []
            if len(p.edges) <= 12000:
                try:
                    for table in p.find_tables():
                        matrix = table.extract()
                        if len(matrix)>=2 and max((len(row) for row in matrix),default=0)>=2:
                            tables.append({'tipo':'tabla','bbox':[round(x,2) for x in table.bbox],
                                           'filas':matrix,'celdas_bbox':[[list(c) if c else None for c in row.cells] for row in table.rows],
                                           'texto':'\n'.join(' | '.join(c or '' for c in row) for row in matrix),
                                           'alertas':['TABLA_REQUIERE_REVISION'],'cabeceras_validadas':False})
                except Exception as error:
                    alerts.append('TABLAS_NO_EXTRAIDAS:'+type(error).__name__)
            else:
                alerts.append('EXCESO_GEOMETRIA_TABLAS_NO_ANALIZADAS')
            outside = [w for w in words if not any(centro_dentro(w,t['bbox']) for t in tables)]
            # Partir por bandas alrededor de tablas de ancho completo evita invertir texto y tablas.
            separators = sorted([t for t in tables if t['bbox'][2]-t['bbox'][0] > p.width*0.5],key=lambda t:t['bbox'][1])
            blocks, columns, last_y, assigned = [], False, -1, set()
            for table in separators:
                band = [w for w in outside if last_y <= w['top'] < table['bbox'][1]]
                part, detected = bloques_texto(band,p.width)
                blocks.extend(part)
                assigned.update(id(w) for w in band)
                blocks.append(table)
                columns |= detected
                last_y = table['bbox'][3]
            tail = [w for w in outside if w['top']>=last_y]
            part, detected = bloques_texto(tail,p.width)
            assigned.update(id(w) for w in tail)
            blocks.extend(part)
            columns |= detected
            remaining = [w for w in outside if id(w) not in assigned]
            if remaining:
                extra, detected = bloques_texto(remaining,p.width)
                blocks.extend(extra)
                columns |= detected
                alerts.append('TEXTO_LATERAL_A_TABLA_REVISAR_ORDEN')
            blocks.extend(t for t in tables if t not in separators)
            if columns:
                alerts.append('COLUMNAS_RECONSTRUIDAS_REVISAR')
            if tables:
                alerts.append('TABLAS_REQUIEREN_REVISION')
            images = [{'bbox':[round(i[k],2) for k in ('x0','top','x1','bottom')]} for i in p.images]
            method, ocr_text, confidence = 'NATIVO', None, None
            original_ocr,ocr_columns=None,False
            if necesita_ocr(raw,images,float(p.width),float(p.height)):
                alerts.append('TEXTO_NATIVO_ESCASO' if raw.strip() else 'SIN_TEXTO_NATIVO')
                if ocr and (images or p.curves):
                    try:
                        ocr_text,confidence,original_ocr,ocr_columns = ocr_page(render,index)
                        if ocr_text:
                            blocks=[{'tipo':'ocr','bbox':[0,0,float(p.width),float(p.height)],'texto':ocr_text,
                                     'alertas':['OCR_REQUIERE_REVISION'],'confianza_ocr':confidence}]
                            method='OCR'
                            alerts.append('OCR_REQUIERE_REVISION')
                            alerts.append('OCR_ORDEN_RECONSTRUIDO_REVISAR')
                            if ocr_columns:
                                alerts.append('COLUMNAS_OCR_RECONSTRUIDAS_REVISAR')
                            if confidence<70:
                                alerts.append('OCR_BAJA_CONFIANZA')
                        else:
                            alerts.append('OCR_SIN_RESULTADO')
                    except (subprocess.SubprocessError,FileNotFoundError) as error:
                        alerts.append('OCR_NO_COMPLETADO:'+type(error).__name__)
                elif not words and not images and not p.curves and not p.lines and not p.rects:
                    alerts.append('PAGINA_VACIA')
                elif not ocr:
                    alerts.append('OCR_NO_SOLICITADO')
            if images:
                alerts.append('IMAGENES_NO_INTERPRETADAS')
            for n,block in enumerate(blocks,1):
                block['id']=f'p{index+1}-b{n}'
                block['texto']=limpiar(block['texto'])
                block['sha256_texto']=sha(block['texto'])
                for fragment in fragmentar(block['texto']):
                    chunks.append(fragment | {'orden':len(chunks)+1,'pagina_pdf':index+1,'bloque_id':block['id'],
                                             'tipo':block['tipo'],'origen':method,'alertas':sorted(set(alerts+block['alertas']))})
            pages.append({'pagina_pdf':index+1,'ancho':float(p.width),'alto':float(p.height),
                          'coordenadas':'puntos_pdf_origen_superior_izquierdo','texto_nativo_original':raw,
                          'sha256_texto_nativo':sha(raw),'texto_lectura':'\n\n'.join(b['texto'] for b in blocks),
                          'metodo':method,'ocr_texto':ocr_text,'confianza_ocr':confidence,'columnas_detectadas':columns or ocr_columns,
                          'ocr_texto_original_motor':original_ocr,'ocr_orden_reconstruido':method=='OCR',
                          'tablas':len(tables),'imagenes':images,'bloques':blocks,'alertas':sorted(set(alerts))})
            p.close()
        total_pages=len(pdf.pages)
    return {'schema_version':'mundus-datos-estructurados-v1','algoritmo':ALGORITMO,
            'sha256_pdf':hashlib.sha256(data).hexdigest(),'total_paginas_pdf':total_pages,
            'desde':desde,'hasta':end_page,'cobertura_completa':desde==1 and end_page==total_pages,
            'motores':{'pdfplumber':importlib.metadata.version('pdfplumber'),'pypdfium2':importlib.metadata.version('pypdfium2'),
                       'ocr':'tesseract spa+eng' if ocr else 'no solicitado'},
            'offset_unidad':'UTF-16','offset_sobre':'bloques.texto','offset_fin_exclusivo':True,
            'hash_codificacion':'UTF-8','validacion_humana':False,'contiene_llm':False,
            'paginas':pages,'fragmentos':chunks,
            'resumen':{'paginas':len(pages),'paginas_ocr':sum(p['metodo']=='OCR' for p in pages),
                       'paginas_columnas':sum(p['columnas_detectadas'] for p in pages),
                       'tablas':sum(p['tablas'] for p in pages),'fragmentos':len(chunks),
                       'paginas_con_alertas':sum(bool(p['alertas']) for p in pages)}}


if __name__=='__main__':
    import sys
    sys.stdout.reconfigure(encoding='utf-8')
    print(json.dumps(extraer(sys.argv[1],int(sys.argv[2]),int(sys.argv[3]),sys.argv[4]=='true'),ensure_ascii=False))

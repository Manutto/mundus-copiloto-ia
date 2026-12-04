import hashlib
import shutil
import tempfile
import unittest
from pathlib import Path

from extractor import bloques_texto, extraer, fragmentar


def pdf_simple(path, stream):
    objects = [b'<< /Type /Catalog /Pages 2 0 R >>',
               b'<< /Type /Pages /Kids [3 0 R] /Count 1 >>',
               b'<< /Type /Page /Parent 2 0 R /MediaBox [0 0 600 800] /Resources << /Font << /F1 4 0 R >> >> /Contents 5 0 R >>',
               b'<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>',
               b'<< /Length '+str(len(stream)).encode()+b' >>\nstream\n'+stream+b'\nendstream']
    data=b'%PDF-1.4\n'; offsets=[0]
    for n,obj in enumerate(objects,1):
        offsets.append(len(data));data+=str(n).encode()+b' 0 obj\n'+obj+b'\nendobj\n'
    xref=len(data);data+=b'xref\n0 6\n0000000000 65535 f \n'
    data+=b''.join(f'{o:010d} 00000 n \n'.encode() for o in offsets[1:])
    data+=b'trailer\n<< /Size 6 /Root 1 0 R >>\nstartxref\n'+str(xref).encode()+b'\n%%EOF'
    path.write_bytes(data)


class ExtractorTests(unittest.TestCase):
    def test_ocr_conserva_palabras_cortas_y_superindices_en_su_linea(self):
        from extractor import ordenar_ocr
        rows=[]
        for text,x,top,height in [('3.',40,100,12),('Que',100,100,12),('el',125,103,9),('proyecto',140,103,9),('consiste',195,103,9),('en',245,103,9),('465',270,100,12),('m³',300,97,15)]:
            rows.append({'text':text,'left':x,'top':top,'width':20 if text!='proyecto' else 50,'height':height,'block_num':'1' if x==40 else '2','par_num':'1','line_num':'1'})
        text,columns=ordenar_ocr(rows,600,scale=1)
        self.assertIn('3. Que el proyecto consiste en 465 m³',text)
        self.assertCountEqual(text.split(),[row['text'] for row in rows])

    def test_ocr_reune_numero_del_margen_con_su_parrafo_sin_perder_palabras(self):
        from extractor import ordenar_ocr
        def word(text,x,y,w=40):return {'text':text,'left':x,'top':y,'width':w,'height':10}
        rows=[word('3.',40,100,12),word('14.',40,160,18),word('Que',100,100,20),word('el',125,100,10),word('Proyecto',140,100,55),word('consiste',200,100,50),word('Que',100,160,20),word('se',125,160,10),word('señala',140,160,40),word('PAS',185,160,25),word('87',215,160,12)]
        text,columns=ordenar_ocr(rows,600,scale=1)
        self.assertIn('3. Que el Proyecto consiste',text);self.assertIn('14. Que se señala PAS 87',text)
        self.assertFalse(columns)
        self.assertCountEqual(text.split(),[row['text'] for row in rows])

    def test_ocr_no_intercala_columnas_reales(self):
        from extractor import ordenar_ocr
        rows=[]
        for i in range(12):
            for x,y,text in [(40,100+i*15,f'Izquierda-{i}'),(330,105+i*15,f'Derecha-{i}')]:
                rows.append({'text':text,'left':x,'top':y,'width':110,'height':10})
        text,columns=ordenar_ocr(rows,600,scale=1)
        self.assertTrue(columns);self.assertLess(text.index('Izquierda-11'),text.index('Derecha-0'))
        self.assertCountEqual(text.split(),[row['text'] for row in rows])

    def test_detecta_escaneo_con_pie_digital_y_no_confunde_logo(self):
        from extractor import necesita_ocr
        header='Documento firmado electrónicamente, código de verificación 1234567890.'
        self.assertTrue(necesita_ocr(header,[{'bbox':[0,0,600,800]}],600,800))
        self.assertFalse(necesita_ocr(header,[{'bbox':[0,0,100,60]}],600,800))
        self.assertFalse(necesita_ocr('Contenido completo. '*100,[{'bbox':[0,0,600,800]}],600,800))

    def test_columnas_no_intercaladas_y_hash_original(self):
        with tempfile.TemporaryDirectory() as directory:
            path=Path(directory)/'columnas.pdf'
            text='\n'.join(f'BT /F1 11 Tf 40 {740-i*15} Td (Izquierda fila {i} con texto.) Tj ET\nBT /F1 11 Tf 330 {734-i*15} Td (Derecha fila {i} con texto.) Tj ET' for i in range(12))
            pdf_simple(path,text.encode())
            result=extraer(path,1,1,False);page=result['paginas'][0]
            self.assertTrue(page['columnas_detectadas'])
            read=page['texto_lectura']
            self.assertLess(read.index('Izquierda fila 11'),read.index('Derecha fila 0'))
            self.assertEqual(hashlib.sha256(path.read_bytes()).hexdigest(),result['sha256_pdf'])
            self.assertTrue(result['cobertura_completa'])

    def test_tabla_preserva_matriz_y_no_duplica_texto(self):
        with tempfile.TemporaryDirectory() as directory:
            path=Path(directory)/'tabla.pdf'
            text='0.5 w\n40 600 m 400 600 l S\n40 650 m 400 650 l S\n40 700 m 400 700 l S\n40 600 m 40 700 l S\n220 600 m 220 700 l S\n400 600 m 400 700 l S\n'
            text+='BT /F1 12 Tf 50 675 Td (Parametro) Tj ET\nBT /F1 12 Tf 230 675 Td (Valor) Tj ET\nBT /F1 12 Tf 50 625 Td (Limite) Tj ET\nBT /F1 12 Tf 230 625 Td (42) Tj ET'
            pdf_simple(path,text.encode());page=extraer(path,1,1,False)['paginas'][0]
            tables=[b for b in page['bloques'] if b['tipo']=='tabla']
            self.assertEqual([['Parametro','Valor'],['Limite','42']],tables[0]['filas'])
            self.assertEqual(1,page['texto_lectura'].count('Parametro'))

    def test_blanco_no_inventa_ocr(self):
        with tempfile.TemporaryDirectory() as directory:
            path=Path(directory)/'vacio.pdf';pdf_simple(path,b'')
            page=extraer(path,1,1,True)['paginas'][0]
            self.assertIn('PAGINA_VACIA',page['alertas']);self.assertEqual([],page['bloques'])

    def test_offsets_utf16_son_citas_exactas_y_cubren_texto(self):
        text=('Permiso á sectorial 🌳 123;\n'*190).strip();encoded=text.encode('utf-16-le');covered=set()
        chunks=list(fragmentar(text));self.assertGreater(len(chunks),2)
        for c in chunks:
            self.assertLessEqual(c['offset_fin']-c['offset_inicio'],1600)
            self.assertEqual(c['texto'],encoded[c['offset_inicio']*2:c['offset_fin']*2].decode('utf-16-le'))
            self.assertEqual(c['sha256_texto'],hashlib.sha256(c['texto'].encode()).hexdigest())
            covered.update(range(c['offset_inicio'],c['offset_fin']))
        for i in range(len(encoded)//2):
            if i not in covered:self.assertTrue(encoded[i*2:i*2+2].decode('utf-16-le').isspace())

    @unittest.skipUnless(shutil.which('tesseract'),'OCR se verifica dentro del contenedor')
    def test_ocr_real_imagen_sin_texto_nativo(self):
        from PIL import Image,ImageDraw,ImageFont
        with tempfile.TemporaryDirectory() as directory:
            path=Path(directory)/'escaneo.pdf';image=Image.new('RGB',(1400,800),'white')
            font=ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf',50)
            ImageDraw.Draw(image).text((70,180),'Permiso ambiental sectorial 140',font=font,fill='black')
            image.save(path,'PDF',resolution=150);image.close()
            page=extraer(path,1,1,True)['paginas'][0]
            self.assertEqual('OCR',page['metodo']);self.assertIn('140',page['ocr_texto'])
            self.assertEqual('',page['texto_nativo_original']);self.assertIn('OCR_REQUIERE_REVISION',page['alertas'])


if __name__=='__main__':unittest.main()

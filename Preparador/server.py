import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs,urlsplit

BUSY=threading.BoundedSemaphore(1)
MAX_BYTES=50*1024*1024


class Handler(BaseHTTPRequestHandler):
    def send(self,status,body,kind='application/json'):
        data=json.dumps(body,ensure_ascii=False).encode() if kind=='application/json' else body
        self.send_response(status)
        self.send_header('Content-Type',kind)
        self.send_header('Content-Length',str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def do_GET(self):
        if self.path=='/health':
            self.send(200,{'status':'UP','llm':False})
        else:
            self.send(404,{'error':'Ruta desconocida'})

    def do_POST(self):
        parsed=urlsplit(self.path)
        if parsed.path!='/extract':
            self.send(404,{'error':'Ruta desconocida'})
            return
        if not BUSY.acquire(blocking=False):
            self.send(503,{'error':'Hay una extracción activa; reintenta después.'})
            return
        try:
            length=int(self.headers.get('Content-Length','0'))
            if not 0<length<=MAX_BYTES:
                self.send(413,{'error':'PDF vacío o mayor a 50 MiB.'})
                return
            self.connection.settimeout(60)
            data=self.rfile.read(length)
            if len(data)!=length or b'%PDF-' not in data[:1024]:
                self.send(400,{'error':'Contenido PDF inválido.'})
                return
            args=parse_qs(parsed.query)
            start=int(args.get('desde',['1'])[0])
            end=int(args.get('hasta',['100'])[0])
            use_ocr=args.get('ocr',['true'])[0]
            if start<1 or end<start or end>5000 or end-start>=100 or use_ocr not in ('true','false'):
                raise ValueError('Parámetros inválidos')
            with tempfile.TemporaryDirectory(prefix='pdf-') as directory:
                path=Path(directory)/'original.pdf'
                path.write_bytes(data)
                result=subprocess.run([sys.executable,str(Path(__file__).with_name('extractor.py')),str(path),
                                       str(start),str(end),use_ocr],capture_output=True,timeout=int(os.getenv('EXTRACTION_TIMEOUT','900')))
                if result.returncode:
                    self.send(422,{'error':'No se pudo extraer el PDF.','detalle':result.stderr.decode('utf-8',errors='replace')[-600:]})
                else:
                    self.send(200,result.stdout,'application/json; charset=utf-8')
        except subprocess.TimeoutExpired:
            self.send(504,{'error':'Tiempo máximo de extracción agotado; reduce el rango de páginas.'})
        except (ValueError,OSError) as error:
            self.send(400,{'error':str(error)[:200]})
        finally:
            BUSY.release()


if __name__=='__main__':
    ThreadingHTTPServer(('0.0.0.0',8090),Handler).serve_forever()

"""Secciona una DdP a partir del texto por página extraído por el backend."""
import json
import re
import sys
import unicodedata
from collections import Counter, defaultdict
from difflib import SequenceMatcher
from pathlib import Path
from subprocess import SubprocessError

from paquete_datos import id_fragmento, sha

ENCABEZADO = re.compile(r"^(\d+(?:\.\d+){0,6})\.?\s+([^\W\d_].*)$", re.UNICODE)


def normalizar(texto):
    return "".join(
        c for c in unicodedata.normalize("NFKD", texto.lower()) if c.isalnum()
    )


def coincide(titulo, linea):
    esperado = normalizar(titulo)
    observado = normalizar(linea)
    if min(len(esperado), len(observado)) < 5:
        return False
    if esperado.startswith(observado) or observado.startswith(esperado):
        return True
    longitud = min(len(esperado), len(observado), 50)
    return SequenceMatcher(None, esperado[:longitud], observado[:longitud]).ratio() >= 0.82


def fragmentar(pagina, inicio, fin):
    while inicio < fin:
        corte = min(inicio + 1500, fin)
        if corte < fin:
            espacio = pagina.rfind(" ", inicio + 1000, corte)
            if espacio != -1:
                corte = espacio
        bruto = pagina[inicio:corte]
        texto = bruto.strip()
        if texto:
            desde = inicio + len(bruto) - len(bruto.lstrip())
            hasta = desde + len(texto)
            assert pagina[desde:hasta] == texto
            yield desde, hasta, texto
        if corte == fin:
            break
        inicio = corte - 150


INDICES = {
    "indice", "contenido", "contenidos", "indicedecontenido", "indicedecontenidos",
    "tabladecontenido", "tabladecontenidos", "indicematerias", "indicedematerias",
}
OTROS_INDICES = (
    "indicetabla", "indicedetabla", "indicefigura", "indicedefigura", "indicedecuadro",
    "indicedeanexo", "indicedeapendice", "indicedecartografia", "indicesdetabla",
)
FIN_ENTRADA = re.compile(
    r"(?<![.\s])(?:\s*+\.)++\s*+(\d++)\s*+$|(?<!\s)\s++\d++-\s*+(\d++)\s*+$"
)
FIN_CONTINUACION = re.compile(r"(?<=\))\s++(\d++)\s*+$")
FIN_SIN_GUIA = re.compile(r"(?<!\s)\s++(\d++)\s*+$")
NUMERO_FINAL = re.compile(r"(?:^|\s)(?:\d+-)?(\d+)(?:\s+de\s+\d+)?$")


def leer_indice(paginas):
    indice = []
    pendientes = []
    entrada = None
    inicio = None
    ultimo = None

    def cerrar(entrada):
        if entrada is None:
            return
        codigo, titulo = entrada
        fin = FIN_SIN_GUIA.search(titulo)
        if fin:
            indice.append((codigo, titulo[:fin.start()].strip(), int(fin[1])))
        else:
            pendientes.append(entrada)

    for numero, lineas in enumerate(paginas[:20], 1):
        for linea in lineas:
            clave = normalizar(linea)
            if inicio is None:
                if clave in INDICES:
                    inicio = numero
                continue
            if clave.startswith(OTROS_INDICES) or clave in {"tablas", "figuras", "anexos"}:
                cerrar(entrada)
                return indice, pendientes, ultimo
            seccion = ENCABEZADO.match(linea)
            if seccion:
                cerrar(entrada)
                entrada = seccion.groups()
            elif entrada:
                entrada = entrada[0], entrada[1] + " " + linea
            if not entrada:
                continue
            codigo, texto = entrada
            fin = FIN_ENTRADA.search(texto) or FIN_CONTINUACION.search(texto)
            if fin:
                pagina = next(valor for valor in fin.groups() if valor)
                indice.append((codigo, texto[:fin.start()].strip(), int(pagina)))
                ultimo = numero
                entrada = None
    return indice, pendientes, ultimo


def firma_margen(linea):
    return NUMERO_FINAL.sub("#", linea)


def preparar_paginas(paginas, ultima_indice):
    margenes = Counter()
    for lineas in paginas[ultima_indice:]:
        margenes.update({firma_margen(l) for l in lineas[:6] + lineas[-6:]
                        if not ENCABEZADO.match(l)})
    repetidos = {l for l, n in margenes.items() if n >= max(4, len(paginas) // 5)}
    for numero, lineas in enumerate(paginas[ultima_indice:], ultima_indice + 1):
        candidatas = []
        conservar = []
        for i, linea in enumerate(lineas):
            margen = i < 6 or i >= len(lineas) - 6
            firma = firma_margen(linea)
            if margen and firma in repetidos:
                if firma != linea:
                    candidatas.append(int(NUMERO_FINAL.search(linea)[1]))
                continue
            conservar.append(linea)
        yield numero, "\n".join(conservar), candidatas


def localizar(paginas, indice):
    por_codigo = defaultdict(list)
    for i, (codigo, titulo, impresa) in enumerate(indice):
        por_codigo[codigo].append((i, titulo, impresa))
    alternativas = defaultdict(list)
    for numero, texto, impresas in paginas:
        for linea in re.finditer(r"[^\n]+", texto):
            seccion = ENCABEZADO.match(linea[0])
            if not seccion or seccion[1] not in por_codigo or FIN_ENTRADA.search(linea[0]):
                continue
            for i, titulo, impresa in por_codigo[seccion[1]]:
                if normalizar(titulo) == normalizar(seccion[2]) or coincide(titulo, seccion[2]):
                    alternativas[i].append((numero, linea.start(), impresas, impresa))
    origen = next(
        (opciones[0][0] - opciones[0][3] for i in range(len(indice))
         if (opciones := alternativas[i])), 0
    )
    resultado = {}
    anterior = (0, 0)
    for i in range(len(indice)):
        opciones = [op for op in alternativas[i] if op[:2] > anterior]
        if not opciones:
            continue
        numero, offset, impresas, impresa = min(
            opciones, key=lambda op: (min((abs(p - op[3]) for p in op[2]), default=99),
                                      abs(op[0] - op[3] - origen), op[0], op[1])
        )
        resultado[i] = numero, offset
        origen = numero - impresa
        anterior = numero, offset
    return resultado


FASES_DIA = {"construccion": "1.7", "operacion": "1.8", "cierre": "1.9"}
ALIAS_GENERALES_DIA = {
    "1.2.1": ("Identificación del proponente del proyecto o actividad", "Antecedentes del titular",
              "Antecedentes del Titular del Proyecto"),
    "1.2.2": ("Antecedentes del Representante Legal", "Antecedentes del Representante Legal del Proyecto"),
    "1.3.1": ("Nombre del proyecto",),
    "1.3.3": ("Objetivo del proyecto", "Objetivo general"),
    "1.3.4": ("Tipología de proyecto", "Tipología del proyecto", "Tipología de ingreso del proyecto al SEIA",
              "Tipología del proyecto según el artículo 3° del Reglamento del SEIA"),
    "1.3.5": ("Monto de inversión", "Monto de inversión del proyecto", "Monto estimado de inversión"),
    "1.3.6": ("Vida útil", "Vida útil del proyecto o actividad"),
    "1.3.7": ("Mano de obra por fase del proyecto", "Mano de obra"),
    "1.5.1": ("División político-administrativa", "Localización político-administrativa del proyecto",
              "División político-administrativa a nivel regional, provincial y comunal"),
    "1.5.3": ("Superficie del proyecto", "Superficie total que comprenderá el proyecto"),
    "1.5.4": ("Obras de acceso", "Vías de acceso al proyecto", "Caminos de acceso al proyecto"),
    "1.6.1": ("Obras temporales", "Instalaciones temporales"),
    "1.6.2": ("Obras permanentes", "Instalaciones permanentes"),
}
PREFIJO_OBRAS_FASE = re.compile(r"^(?:descripcion(?: de)?(?: las)? )?partes obras y acciones\b")
TITULO_FASE = re.compile(r"^(?:descripcion (?:de )?(?:(?:las )?actividades (?:de )?)?(?:la )?)?fase (?:de )?"
                         r"(construccion|operacion|cierre)(?: eventual)?$")
MENCION_FASE = re.compile(
    r"\bfase (?:de )?(construccion|operacion|cierre)\b|\b(?:durante|asociad[ao]s? [a]) "
    r"(?:la |el )?(construccion|operacion|cierre)\b"
)


def palabras(titulo):
    titulo = unicodedata.normalize("NFKD", titulo.split(" (", 1)[0].lower())
    sin_tildes = "".join(letra for letra in titulo if not unicodedata.combining(letra))
    return " ".join(re.findall(r"[a-z0-9]+", sin_tildes))


def codigo_por_fase(titulo, fase):
    if not fase:
        return None
    codigo = FASES_DIA[fase]
    if TITULO_FASE.fullmatch(titulo):
        return codigo
    if PREFIJO_OBRAS_FASE.match(titulo):
        return codigo + ".1"
    if titulo.startswith("fecha ") and {"inicio", "termino"} <= set(titulo.split()):
        return codigo + ".2"
    if re.match(r"^mano de obra(?:$| requerida\b| fase\b| de la fase\b| para la fase\b| asociada\b)", titulo):
        return codigo + ".4"
    if re.match(r"^(?:descripcion de (?:la provision de |como se proveeran los )?|provision (?:de )?)?"
                r"suministros basicos\b", titulo):
        return codigo + (".6" if fase == "operacion" else ".5")
    if fase == "operacion" and titulo in {"descripcion de actividades de mantencion y conservacion",
                                         "actividades de mantencion y conservacion",
                                         "actividades de mantencion y o conservacion",
                                         "actividades de mantencion"}:
        return "1.8.5"
    residuos = re.fullmatch(r"(?:(?:cantidad|cuantificacion) y manejo de )?"
                           r"residuos (solidos|liquidos)(?: industriales no peligrosos| peligrosos)?", titulo)
    sustancias = re.fullmatch(r"(?:cantidad y manejo de )?productos quimicos y (?:otras )?sustancias", titulo)
    if residuos or sustancias:
        inicio = 10 if fase == "operacion" else 8
        desplazamiento = {"solidos": 0, "liquidos": 1}[residuos[1]] if residuos else 2
        return f"{codigo}.{inicio + desplazamiento}"
    return None


def equivalencias_ddp(indice, forma, catalogo, documento_base=False):
    por_codigo = defaultdict(list)
    por_titulo = defaultdict(set)
    for entrada in catalogo:
        if forma not in entrada.get("aplicaA", ["DIA", "EIA"]):
            continue
        codigo = entrada["codigo"]
        codigo_origen = entrada.get("codigoEia", codigo) if forma == "EIA" else codigo
        if not codigo_origen:
            continue
        titulo = (entrada.get("tituloEia") or entrada["titulo"]) if forma == "EIA" else entrada["titulo"]
        if codigo not in por_codigo[codigo_origen]:
            por_codigo[codigo_origen].append(codigo)
        por_titulo[normalizar(titulo.split(" (", 1)[0])].add(codigo_origen)

    if forma == "DIA":
        for codigo, titulos in ALIAS_GENERALES_DIA.items():
            if codigo in por_codigo:
                for titulo in titulos:
                    por_titulo[normalizar(titulo)].add(codigo)

    resultado = []
    fases_por_seccion = {}
    for codigo, titulo, _ in indice:
        if documento_base:
            # Solo las dos DdP fuente de C1 comparten su numeración por definición.
            resultado.append(por_codigo.get(codigo, []))
            continue
        opciones = por_titulo.get(normalizar(titulo.split(" (", 1)[0]), set())
        if forma == "DIA":
            nombre = palabras(titulo)
            encabezado_fase = TITULO_FASE.fullmatch(nombre)
            fases_explicitas = {a or b for a, b in MENCION_FASE.findall(nombre)}
            ruta = codigo.split(".")
            fase_heredada = next((fases_por_seccion[prefijo] for i in range(len(ruta) - 1, 0, -1)
                                  if (prefijo := ".".join(ruta[:i])) in fases_por_seccion), None)
            fase = next(iter(fases_explicitas)) if len(fases_explicitas) == 1 else fase_heredada
            if encabezado_fase:
                fase = encabezado_fase[1]
                fases_por_seccion[codigo] = fase
            por_fase = codigo_por_fase(nombre, fase)
            if por_fase in por_codigo:
                opciones = {por_fase}
        if len(opciones) == 1:
            resultado.append(por_codigo[next(iter(opciones))])
        elif forma == "EIA" and codigo in opciones:
            resultado.append(por_codigo[codigo])
        else:
            resultado.append([])
    return resultado


def procesar(ficha, paginas_pdf, ocr=None, catalogo=(), documento_base=False):
    expediente = ficha["expediente"]
    checksum = ficha["sha256"]
    originales = [[linea.strip() for linea in p.splitlines() if linea.strip()]
                  for p in paginas_pdf]
    ocr = ocr or {}
    indice, pendientes, ultimo = leer_indice(originales)
    if not indice:
        raise ValueError(f"No se encontró el índice de {expediente}")
    paginas = list(preparar_paginas(originales, ultimo))
    detecciones = localizar(paginas, indice)
    por_pagina = defaultdict(list)
    for entrada, (pagina, offset) in detecciones.items():
        por_pagina[pagina].append((offset, entrada))
    fuente_id = f"proyecto:{expediente}:ddp:{checksum}"
    fuente = {"titulo": ficha["titulo_capitulo"] + " — " + ficha["nombre"],
              "tipo": "DDP", "sha256": checksum}
    if ficha.get("pdf"):
        fuente["url"] = ficha["pdf"]
    if ficha.get("archivo"):
        fuente["archivo"] = ficha["archivo"]
    codigos = equivalencias_ddp(indice, ficha["forma_presentacion"], catalogo, documento_base)
    actual = None
    filas = []
    for numero, texto, impresas in paginas:
        desde = 0
        utf16 = texto.encode("utf-16-le")
        for hasta, siguiente in por_pagina[numero] + [(len(texto), None)]:
            if actual is not None:
                codigo, titulo, pagina_indice = indice[actual]
                for inicio, fin, fragmento in fragmentar(texto, desde, hasta):
                    oi = len(texto[:inicio].encode("utf-16-le")) // 2
                    of = oi + len(fragmento.encode("utf-16-le")) // 2
                    assert utf16[oi * 2:of * 2].decode("utf-16-le") == fragmento
                    assert len(fragmento) <= 1500
                    bloque = f"pagina:{numero}"
                    filas.append({
                        "schema_version": "mundus-contexto-v1",
                        "id": id_fragmento(fuente_id, bloque, oi, of, fragmento),
                        "fuente_id": fuente_id, "fuente": fuente, "bloque_id": bloque,
                        "offset_inicio": oi, "offset_fin": of, "offset_unidad": "UTF-16",
                        "offset_fin_exclusivo": True, "texto": fragmento,
                        "sha256_texto": sha(fragmento),
                        "metadatos": {
                            "expediente_id": ficha.get("expediente_oficial", expediente),
                            "proyecto": ficha["nombre"],
                            "pagina_pdf": numero, "origen": "OCR" if numero in ocr else "PDF",
                            "pagina_impresa": impresas[0] if len(set(impresas)) == 1 else None,
                            "offset_sobre": "texto_pagina_ddp",
                            "seccion_ddp": codigos[actual][0] if codigos[actual] else None,
                            "secciones_ddp": codigos[actual],
                            "seccion_ddp_origen": codigo,
                            "titulo_seccion_ddp": titulo, "tipologia": ficha["tipologia_seia"],
                            "pagina_indice_seccion": pagina_indice,
                            "forma_presentacion": ficha["forma_presentacion"],
                        },
                        "alertas": (["EXTRACCION_VISUAL_SIN_VALIDAR"]
                                    + (["SECCION_DDP_SIN_EQUIVALENCIA"] if not codigos[actual] else [])
                                    + ([ocr[numero]] if numero in ocr else [])),
                        "validado_para_llm": False, "estado_revision": "PENDIENTE",
                        "rol": "CONTEXTO_DOCUMENTAL",
                    })
            desde = hasta
            if siguiente is not None:
                actual = siguiente
    detalle = [
        (expediente, codigo, titulo, impresa, detecciones.get(i, (None,))[0])
        for i, (codigo, titulo, impresa) in enumerate(indice)
    ]
    return filas, detalle, pendientes


def main(entrada, pdf):
    solicitud = json.loads(entrada.read_text(encoding="utf8"))
    paginas = solicitud["paginas"]
    revisar = [i for i, p in enumerate(paginas) if len(re.sub(r"\s", "", p)) < 40]
    ocr = {}
    if revisar:
        import pypdfium2
        from extractor import ocr_page

        with pypdfium2.PdfDocument(pdf) as documento:
            for indice in revisar:
                try:
                    texto, confianza, _, _ = ocr_page(documento, indice)
                except (OSError, SubprocessError):
                    ocr[indice + 1] = "OCR_NO_COMPLETADO"
                    continue
                if texto.strip():
                    paginas[indice] = texto
                    ocr[indice + 1] = "OCR_BAJA_CONFIANZA" if confianza < 75 else "OCR_REVISAR"
    filas, detalle, pendientes = procesar(solicitud["ficha"], paginas, ocr, solicitud["catalogo"])
    resultado = {
        "secciones_detectadas": sum(fila[-1] is not None for fila in detalle),
        "secciones_indice": len(detalle) + len(pendientes),
        "paginas_sin_texto": sum(not pagina.strip() for pagina in paginas),
        "paginas_ocr": sum(alerta != "OCR_NO_COMPLETADO" for alerta in ocr.values()),
        "fragmentos": filas,
    }
    print(json.dumps(resultado, ensure_ascii=False))


if __name__ == "__main__":
    main(*(Path(arg) for arg in sys.argv[1:]))

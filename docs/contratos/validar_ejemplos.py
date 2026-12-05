"""Valida que los ejemplos C1–C4 sean JSON válido y coherentes entre sí.

Uso (desde la raíz del repo):  python docs/contratos/validar_ejemplos.py
Solo usa la biblioteca estándar. Devuelve código 1 si encuentra errores.
"""
import json
import re
import sys
from datetime import date
from pathlib import Path

RAIZ = Path(__file__).resolve().parents[2]
CONTRATOS = RAIZ / "docs" / "contratos"
SDI = RAIZ / "Backend" / "src" / "main" / "resources" / "sdi"
# Mini-corpus versionado de guías públicas del SEA (DAS, sección 5.2): referencia para comparar C3.
FRAGMENTOS = RAIZ / "eval" / "rag" / "corpus_prueba.jsonl"
# Copia del ejemplo C2 que usan las pruebas JUnit (el contenedor de pruebas solo monta Backend/).
C2_PRUEBAS = RAIZ / "Backend" / "src" / "test" / "resources" / "mundus" / "proyecto-lat-completo.json"
# Copia para el botón "Cargar ejemplo LAT" del formulario (Prettier la reformatea; se compara el JSON).
C2_MOCK_FRONTEND = RAIZ / "Frontend" / "src" / "mocks" / "proyecto-lat.json"

MOTIVOS_EDICION = {"CAMBIO_PROYECTO", "ANTECEDENTES_FALTANTES", "REVISION_CLIENTE", "LEVANTAMIENTO_COMENTARIOS"}
MOTIVOS = MOTIVOS_EDICION | {"CREACION"}  # CREACION solo en la v1 (D20)
ESTADOS_CAMPO = {"DISPONIBLE", "PENDIENTE", "NO_APLICA"}
ESTADOS_SECCION = {"RESPALDADA", "PARCIAL", "SIN_INFORMACION"}
FUENTES = {"GUIA", "DDP", "CRITERIO", "PAS"}
HEX64 = re.compile(r"^[0-9a-f]{64}$")

errores: list[str] = []


def error(contrato: str, mensaje: str) -> None:
    errores.append(f"[{contrato}] {mensaje}")


def leer(ruta: Path):
    with ruta.open(encoding="utf-8") as archivo:
        return json.load(archivo)


def faltan(contrato: str, obj: dict, claves: list[str], donde: str = "") -> None:
    for clave in claves:
        if clave not in obj:
            error(contrato, f"{donde}falta la clave '{clave}'")


def es_fecha(texto) -> bool:
    try:
        date.fromisoformat(texto)
        return True
    except (TypeError, ValueError):
        return False


def validar_c1(c1: dict, secciones: dict) -> None:
    for s in c1.get("secciones", []):
        faltan("C1", s, ["codigo", "padre", "codigoEia", "titulo", "tituloEia", "aplicaA",
                         "camposSdi", "consultaBase", "fuentes", "mvp"], f"{s.get('codigo')}: ")
        if s != secciones.get(s.get("codigo")):
            error("C1", f"{s.get('codigo')}: no es una copia exacta de estructura_ddp.json")


def validar_c2(c2: dict, catalogo: dict) -> dict:
    faltan("C2", c2, ["proyectoId", "version", "motivoCambio", "creadoPor", "creadoEn", "nombre",
                      "tipoIngreso", "tipologia", "regiones", "comunas", "pasActivos", "campos"])
    if "region" in c2:
        error("C2", "'region' fue reemplazado por 'regiones' (lista) en D19")
    for clave in ("regiones", "comunas"):
        valor = c2.get(clave)
        if not isinstance(valor, list) or not valor or not all(isinstance(x, str) and x.strip() for x in valor):
            error("C2", f"{clave} debe ser una lista no vacía de textos")
        elif len(set(valor)) != len(valor):
            error("C2", f"{clave} tiene elementos repetidos")
    if c2.get("motivoCambio") not in MOTIVOS:
        error("C2", f"motivoCambio inválido: {c2.get('motivoCambio')}")
    elif (c2.get("version") == 1) != (c2.get("motivoCambio") == "CREACION"):
        error("C2", "la versión 1 lleva motivo CREACION y desde la v2 uno de los 4 motivos de Mundus (D20)")
    if c2.get("tipoIngreso") not in {"DIA", "EIA"}:
        error("C2", "tipoIngreso debe ser DIA o EIA")
    pas_activos = set(c2.get("pasActivos", []))
    campos = {}
    for c in c2.get("campos", []):
        codigo = c.get("codigo")
        donde = f"campo {codigo}: "
        if codigo in campos:
            error("C2", donde + "repetido")
        campos[codigo] = c
        definicion = catalogo.get(codigo)
        if definicion is None:
            error("C2", donde + "no existe en catalogo_sdi.json")
            continue
        if c.get("seccionDdp") != definicion["seccionDdp"]:
            error("C2", donde + f"seccionDdp debe ser {definicion['seccionDdp']}")
        if c.get("unidad") != definicion["unidad"]:
            error("C2", donde + f"unidad debe ser {definicion['unidad']}")
        if definicion["pas"] and definicion["pas"] not in pas_activos:
            error("C2", donde + f"es del PAS {definicion['pas']}, que no está en pasActivos")
        estado = c.get("estado")
        if estado not in ESTADOS_CAMPO:
            error("C2", donde + f"estado inválido: {estado}")
        elif estado == "DISPONIBLE":
            if c.get("valor") in (None, ""):
                error("C2", donde + "DISPONIBLE sin valor")
        elif estado == "PENDIENTE":
            if c.get("valor") is not None:
                error("C2", donde + "PENDIENTE debe tener valor null")
            if not c.get("responsable"):
                error("C2", donde + "PENDIENTE sin responsable")
            if not es_fecha(c.get("fechaEntrega")):
                error("C2", donde + "PENDIENTE sin fechaEntrega ISO (AAAA-MM-DD)")
        elif estado == "NO_APLICA" and definicion["obligatorio"]:
            error("C2", donde + "es obligatorio y no admite NO_APLICA")
        if estado == "DISPONIBLE" and definicion["tipo"] == "texto":
            largo = len(c["valor"])
            if largo < definicion.get("largoMin", 0) or largo > definicion.get("largoMax", 10**9):
                error("C2", donde + f"largo {largo} fuera de rango")
    # Igual que la API: todos los obligatorios (y los del PAS activo) deben venir.
    for codigo, definicion in catalogo.items():
        aplica = definicion["pas"] is None or definicion["pas"] in pas_activos
        if definicion["obligatorio"] and aplica and codigo not in campos:
            error("C2", f"falta el campo obligatorio {codigo} (la API lo rechazaría)")
    return campos


def validar_copia_c2() -> None:
    ejemplo = json.loads((CONTRATOS / "C2_proyecto_sdi.example.json").read_text(encoding="utf-8"))
    for copia in (C2_PRUEBAS, C2_MOCK_FRONTEND):
        if not copia.exists():
            error("C2", f"falta la copia del ejemplo C2: {copia}")
        elif json.loads(copia.read_text(encoding="utf-8")) != ejemplo:
            error("C2", f"{copia.relative_to(RAIZ)} no es idéntico al ejemplo C2; copia el ejemplo")


def validar_c3(c3: dict) -> None:
    faltan("C3", c3, ["fragmentoId", "fuenteTipo", "documentoId", "expedienteId", "titulo",
                      "seccionDdp", "pagina", "texto", "similitud"])
    if not HEX64.match(str(c3.get("fragmentoId"))):
        error("C3", "fragmentoId debe ser un SHA-256 en hexadecimal (64 caracteres)")
    if c3.get("fuenteTipo") not in FUENTES:
        error("C3", f"fuenteTipo inválido: {c3.get('fuenteTipo')}")
    if not 0 <= c3.get("similitud", -1) <= 1:
        error("C3", "similitud debe estar entre 0 y 1")
    if not FRAGMENTOS.exists():
        # Sin referencia no se puede comprobar C3: falla en vez de omitir la comparación (DAS 5.2).
        ruta = FRAGMENTOS.relative_to(RAIZ).as_posix()
        error("C3", f"no se encontró {ruta}; no hay contra qué comparar el ejemplo")
        return
    with FRAGMENTOS.open(encoding="utf-8") as archivo:
        fragmentos = (json.loads(linea) for linea in archivo if linea.strip())
        real = next((f for f in fragmentos if f["id"] == c3["fragmentoId"]), None)
    if real is None:
        error("C3", f"fragmentoId no existe en {FRAGMENTOS.name}")
        return
    esperado = {"fuenteTipo": real["fuente"]["tipo"], "documentoId": real["fuente"]["id"],
                "titulo": real["fuente"]["nombre"], "pagina": real["metadatos"]["pagina_pdf"],
                "texto": real["texto"]}
    for clave, valor in esperado.items():
        if c3.get(clave) != valor:
            error("C3", f"{clave} no coincide con {FRAGMENTOS.name}")


def validar_c4(c4: dict, secciones: dict, campos_c2: dict, c3: dict) -> None:
    faltan("C4", c4, ["codigo", "titulo", "estado", "referencial", "texto", "faltantes",
                      "evidencias", "metadatos"])
    seccion = secciones.get(c4.get("codigo"))
    if seccion is None:
        error("C4", f"la sección {c4.get('codigo')} no existe en C1")
        return
    if c4.get("titulo") != seccion["titulo"]:
        error("C4", "titulo distinto al de C1")
    if c4.get("estado") not in ESTADOS_SECCION:
        error("C4", f"estado inválido: {c4.get('estado')}")
    if c4.get("referencial") is not True:
        error("C4", "referencial debe ser true")
    entregados = {c3.get("fragmentoId")}
    for e in c4.get("evidencias", []):
        for fid in e.get("fragmentoIds", []):
            if fid not in entregados:
                error("C4", f"evidencia {fid} no corresponde a un fragmento entregado (C3)")
    for f in c4.get("faltantes", []):
        faltan("C4", f, ["dato", "motivo", "decisionDependiente", "responsableSugerido"], "faltante: ")
    # Coherencia con C2: los campos de la sección que están PENDIENTE impiden RESPALDADA
    # y deben generar al menos un faltante.
    pendientes = [k for k in seccion["camposSdi"] if campos_c2.get(k, {}).get("estado") == "PENDIENTE"]
    if pendientes:
        if c4.get("estado") == "RESPALDADA":
            error("C4", f"no puede ser RESPALDADA con campos PENDIENTE en C2: {pendientes}")
        if not c4.get("faltantes"):
            error("C4", f"faltan los faltantes de los campos PENDIENTE: {pendientes}")
        if set(pendientes) == set(seccion["camposSdi"]) and c4.get("estado") != "SIN_INFORMACION":
            error("C4", "todos los campos de la sección están PENDIENTE: el estado debe ser SIN_INFORMACION")
    if "[PENDIENTE" not in c4.get("texto", "") and pendientes:
        error("C4", "el texto debe marcar los datos faltantes con [PENDIENTE: ...]")


def main() -> int:
    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(encoding="utf-8")  # La consola de Windows usa cp1252 por defecto.
    try:
        estructura = leer(SDI / "estructura_ddp.json")
        catalogo = {c["codigo"]: c for c in leer(SDI / "catalogo_sdi.json")["campos"]}
        c1 = leer(CONTRATOS / "C1_estructura_ddp.example.json")
        c2 = leer(CONTRATOS / "C2_proyecto_sdi.example.json")
        c3 = leer(CONTRATOS / "C3_fragmento.example.json")
        c4 = leer(CONTRATOS / "C4_seccion_generada.example.json")
    except (OSError, json.JSONDecodeError) as ex:
        print(f"JSON inválido o archivo faltante: {ex}")
        return 1
    secciones = {s["codigo"]: s for s in estructura["secciones"]}
    validar_c1(c1, secciones)
    campos_c2 = validar_c2(c2, catalogo)
    validar_copia_c2()
    validar_c3(c3)
    validar_c4(c4, secciones, campos_c2, c3)
    if errores:
        print("\n".join(errores))
        print(f"{len(errores)} error(es).")
        return 1
    print("OK: C1–C4 son JSON válido y coherentes con el catálogo, C1 y el mini-corpus de eval/rag/.")
    return 0


if __name__ == "__main__":
    sys.exit(main())

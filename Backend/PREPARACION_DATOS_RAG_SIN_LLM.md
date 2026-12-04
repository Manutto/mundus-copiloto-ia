# Mundus SEA — Preparación de documentos sin LLM

## Versión y propósito

Complementa el backend Spring Boot 4 + PostgreSQL que ya almacena 93 PDFs y el catálogo oficial del SEA.
Conserva el JSON extraído y el PDF original: las nuevas tablas son derivadas y reprocesables.
No hay LLM, embeddings, vector DB, OCR automático ni llamadas a IA.

## Respaldo antes de instalar

La migración es aditiva (`CREATE TABLE IF NOT EXISTS`). Aun así, respalda la base `mundus` antes de sustituir archivos.
Por ejemplo, con el contenedor PostgreSQL en ejecución, según cómo esté configurado tu entorno:

```powershell
# Ejemplo si tienes pg_dump instalado y disponible en PATH:
pg_dump -h localhost -p 5432 -U mundus -Fc -f mundus_respaldo.dump mundus
```

Mantén el archivo de respaldo fuera del repositorio y no subas contraseñas al GitHub.

## Cómo ejecutar la primera auditoría + limpieza + fragmentación

1. Copia el proyecto (o sólo los nuevos archivos) sobre tu proyecto actual. No elimines tablas ni volumen Docker.
2. Asegura PostgreSQL en marcha y ejecuta `PptestApplication` desde IntelliJ.
3. Confirma que los 93 PDF siguen visibles en `http://localhost:8080/visor.html`.
4. Abre PowerShell:

```powershell
$lote = Invoke-RestMethod -Method Post -Uri "http://localhost:8080/api/guias/preparacion/lotes"
$lote
Invoke-RestMethod -Uri "http://localhost:8080/api/guias/preparacion/lotes/$($lote.lote_id)" | Format-List *
```

El endpoint inicia un lote **asíncrono**: repite la segunda consulta hasta que el `estado` sea `COMPLETADO` o `COMPLETADO_CON_ERRORES`.

Auditoría agregada:

```powershell
Invoke-RestMethod -Uri "http://localhost:8080/api/guias/preparacion/auditoria" | ConvertTo-Json -Depth 10
```

Lista de documentos y sus indicadores:

```powershell
Invoke-RestMethod -Uri "http://localhost:8080/api/guias/preparacion/documentos?limite=100" | Select-Object -First 5
```

Páginas limpias y alertas de la guía 3:

```powershell
Invoke-RestMethod -Uri "http://localhost:8080/api/guias/preparacion/documentos/GUIA/3/paginas?desde=1&limite=2" | ConvertTo-Json -Depth 10
```

Fragmentos de la guía 3, con offsets, número de página y hash:

```powershell
Invoke-RestMethod -Uri "http://localhost:8080/api/guias/preparacion/documentos/GUIA/3/fragmentos?desde=1&limite=3" | ConvertTo-Json -Depth 10
```

Búsqueda léxica (PostgreSQL FTS español, sin IA) para revisar si el contenido es localizable:

```powershell
Invoke-RestMethod -Uri "http://localhost:8080/api/guias/preparacion/buscar?q=impacto%20ambiental&limite=5" | ConvertTo-Json -Depth 10
```

Reprocesar solamente una versión del documento (sin redescargar PDF):

```powershell
Invoke-RestMethod -Method Post -Uri "http://localhost:8080/api/guias/preparacion/documentos/GUIA/3/reprocesar"
```

O reprocesar todas con el algoritmo actual:

```powershell
$lote = Invoke-RestMethod -Method Post -Uri "http://localhost:8080/api/guias/preparacion/lotes?forzar=true"
```

## Automatización con Spring Boot encendido

- **Diaria 04:00 America/Santiago:** consulta el Excel y sincroniza metadatos. Si faltan PDFs o cambió la ficha de un documento desde la última comprobación, inicia lote `PENDIENTES`.
- **Domingos 05:00 America/Santiago:** inicia lote `VERIFICAR_TODOS` y compara los PDF por SHA-256, incluso si el Excel no cambió.
- **Después de cada lote PDF:** inicia un lote de preparación de versiones aún no procesadas.
- **Diaria 06:30 America/Santiago:** recuperación de versiones preparadas pendientes, por ejemplo después de un reinicio o error.

Todas las descargas del SEA son **secuenciales** y respetan el límite del descargador; no hay 93 conexiones simultáneas. Las horas pueden cambiarse con `SEA_GUIAS_CRON`, `SEA_PDF_VERIFICACION_CRON`, `SEA_PREPARACION_CRON` y la zona con `sea.guias.zona-horaria`.

**Importante:** los cron solo se ejecutan mientras el backend esté encendido. Si Windows está apagado a esas horas, no se crea una ejecución retroactiva automática. Para un servicio 24/7 se necesitará alojar Spring Boot y PostgreSQL en un servidor.

**Importante 2:** la API `POST /api/guias/sincronizar` actualiza el índice manualmente, pero no inicia inmediatamente un lote PDF; usa `POST /api/guias/pdf/lotes?modo=PENDIENTES` si necesitas desencadenarlo en ese momento.

## Política de calidad

- La extracción original (`sea_pdf_version.datos_json`) y los bytes del PDF siguen siendo la fuente de verdad.
- La limpieza conserva referencias legales, puntuación, párrafos, numeraciones, acentos y, en lo posible, espaciado de tablas.
- Normaliza saltos de línea, espacios no separables, Unicode NFC y caracteres invisibles; NO inventa texto ni corrige palabras con IA.
- Identifica `SIN_TEXTO`, `TEXTO_ESCASO`, `CARACTER_REEMPLAZO` y `POSIBLE_CODIFICACION`.
- Las alertas son **heurísticas**, no diagnósticos de OCR ni garantía de calidad.
- Los fragmentos tienen límite de 1.600 caracteres, solapamiento aproximado de 180, no cruzan páginas y mantienen offsets exactos en el texto limpio.
- Las versiones antiguas conservan sus preparaciones. Cambiar el algoritmo requiere actualizar `SeaTextoPreparador.ALGORITMO` y reprocesar.
- La búsqueda FTS actual NO es RAG ni embeddings. Sirve para validar la recuperación textual y apoyar pruebas.

## Tablas agregadas

- `sea_preparacion_version`: versión/algoritmo y métricas auditables.
- `sea_pagina_preparada`: texto limpio y alertas por página.
- `sea_fragmento`: texto, SHA-256, versión, página, offsets y ordinal.
- `sea_preparacion_lote`: estado y contador de trabajos.

## Límites pendientes antes de un RAG fiable

1. Las páginas con mapas, tablas complejas, fotografías o escaneos pueden perder información con PDFBox. Se requiere auditoría visual y OCR selectivo donde corresponda.
2. Los `IDGuía` del XLSX provienen de fórmulas por fila; la identidad documental estable debe reforzarse (p. ej. resolución, título y URL histórica) antes de soportar reorganizaciones grandes del catálogo.
3. Las reglas de fragmentación son deterministas y citables, pero no hacen interpretación semántica de tablas o secciones; ajustar tras evaluar documentos reales.
4. Los endpoints administrativos aún no incluyen autenticación ni permisos. No exponer a Internet ni cargar documentos confidenciales hasta implementarlos.
5. No se ejecutó aquí una compilación Maven ni pruebas contra una base PostgreSQL real. Validar en IntelliJ y con los comandos anteriores antes de dar por cerrada esta etapa.

## Futuro frontend React o Vue

Los endpoints ya proporcionan: catálogo, historial de PDF y sincronizaciones, auditoría, páginas normalizadas, fragmentos y búsqueda. El backend geográfico SEIA también se conserva (`/api/proyectos/area`). El mapa podrá enviar su rectángulo WGS84 a ese endpoint; todavía no se modifica la interfaz actual.

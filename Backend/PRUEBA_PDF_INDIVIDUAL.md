# Piloto: procesar un PDF del SEA sin RAG ni LLM

Este módulo **no procesa las 93 guías automáticamente**. Solo descarga un documento cuando se invoca manualmente el endpoint `POST /api/guias/{tipo}/{id}/procesar-pdf`.

## 0. Antes de comenzar

- Conserva la base PostgreSQL que ya tiene los 93 registros del catálogo. **No ejecutes `docker compose down -v`**, porque elimina el volumen de datos.
- Copia el proyecto sobre una versión respaldada, o abre esta carpeta como proyecto Maven en IntelliJ.
- Verifica que PostgreSQL esté funcionando. `docker compose up -d` si usas Docker.
- Inicia `PptestApplication`.
- `schema.sql` incorpora `sea_pdf_version` con `CREATE TABLE IF NOT EXISTS`, sin borrar `sea_documento` ni `sea_sincronizacion`.

## 1. Elegir UNA guía

Utilizaremos `GUIA/3`, cuyo enlace en el índice XLSX del SEA apunta al PDF `guia_fase_construccion.pdf`. Verifica sus metadatos:

```powershell
Invoke-RestMethod -Uri "http://localhost:8080/api/guias/GUIA/3"
```

Si `enlaces.documento_pdf` está vacío, prueba con `GUIA/1`, ya que la estructura del catálogo puede cambiar.

## 2. Descargar, extraer y guardar PDF + JSON en PostgreSQL

```powershell
Invoke-RestMethod -Method Post -Uri "http://localhost:8080/api/guias/GUIA/3/procesar-pdf" | Format-List *
```

Resultado esperado de la **primera** ejecución: `estado : NUEVA_VERSION`, además de `version_id`, `sha256_pdf`, `paginas`, `caracteres`, `paginas_sin_texto` y `tamano_bytes`.

Si el sitio SEA falla, el endpoint indica HTTP 502 con el motivo y **no inserta una versión parcial**.

## 3. Verificar el resultado

Resumen de la versión activa:

```powershell
Invoke-RestMethod -Uri "http://localhost:8080/api/guias/GUIA/3/pdf" | Format-List *
```

Primeras dos páginas (con texto conservado por página):

```powershell
Invoke-RestMethod -Uri "http://localhost:8080/api/guias/GUIA/3/pdf/paginas?desde=1&limite=2" | ConvertTo-Json -Depth 10
```

Lista de versiones históricas:

```powershell
Invoke-RestMethod -Uri "http://localhost:8080/api/guias/GUIA/3/pdf/versiones"
```

PDF original descargado **desde nuestra propia base de datos**:

```powershell
Invoke-WebRequest -Uri "http://localhost:8080/api/guias/GUIA/3/pdf/original" -OutFile "$env:USERPROFILE\Downloads\sea-guia-3.pdf"
```

## 4. Prueba de idempotencia

Repite el POST:

```powershell
Invoke-RestMethod -Method Post -Uri "http://localhost:8080/api/guias/GUIA/3/procesar-pdf" | Format-List *
```

Si los bytes del servidor SEA no cambiaron, debe responder `estado : SIN_CAMBIOS`, reutilizar el mismo `version_id` y evitar una segunda extracción o inserción. **Sí vuelve a descargar el PDF** para comparar su SHA-256, ya que solo así se pueden detectar reemplazos remotos.

## 5. ¿Cómo se almacena?

La tabla `sea_pdf_version` contiene:

- Clave del registro en el índice (`tipo_documento`, `id_documento`).
- URL oficial del documento y hash `sha256_pdf`.
- `pdf_original BYTEA`: copia binaria del PDF, útil para auditoría y reextracción futura.
- `datos_json JSONB`: metadatos de extracción y una matriz de páginas (`pagina`, `texto`, `caracteres`, `tiene_texto`).
- `es_actual`: versión activa; otras versiones se conservan.
- Tiempos `procesado_en` y `verificado_en`.

Si una página aparece vacía, se indica con `paginas_sin_texto` y `requiere_revision_ocr`. Este piloto **no hace OCR**, no genera fragmentos, embeddings ni llama a modelos de lenguaje.

## Consultas SQL opcionales

```sql
SELECT id, tipo_documento, id_documento, es_actual,
       numero_paginas, paginas_sin_texto, caracteres,
       bytes_pdf, sha256_pdf, procesado_en
FROM sea_pdf_version
ORDER BY id DESC;

SELECT datos_json -> 'paginas' -> 0 ->> 'texto' AS primera_pagina
FROM sea_pdf_version
WHERE tipo_documento = 'GUIA' AND id_documento = 3 AND es_actual = true;
```

## Límites de este piloto

- Límite por defecto: 30 MiB y 600 páginas por documento (configurable con `SEA_PDF_MAX_BYTES` y `SEA_PDF_MAX_PAGINAS`).
- URLs restringidas a `https://sea.gob.cl` o `https://www.sea.gob.cl`; redirecciones son validadas.
- Mantiene el texto tal cual lo extrae PDFBox: tablas e imágenes complejas pueden perder información, y los PDF escaneados requerirán OCR en otra etapa.
- Para las 93 guías conviene incorporar una cola, registro de errores por documento, reintentos y paginación del procesamiento. Todavía no se ha activado ninguna descarga masiva.
- Los IDs del XLSX son fórmulas basadas en la posición de la fila; antes de la ingesta masiva habrá que definir una identidad documental más estable para soportar reordenamientos futuros.
- Este endpoint de desarrollo debe protegerse con autenticación antes de exponerlo a Internet.

## Estado de verificación

Se añadió una prueba unitaria de extracción PDF con dos páginas sintéticas y pruebas de validación de URLs. Se debe ejecutar `mvnw.cmd test` en Windows y la prueba real con el SEA y PostgreSQL en el equipo local. El entorno donde se generó este proyecto no dispone de Maven ni PostgreSQL ni acceso directo al SEA, por lo que no se afirma que esa prueba de extremo a extremo se haya ejecutado aquí.

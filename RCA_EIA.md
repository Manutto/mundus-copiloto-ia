# Extracción de RCA de las EIA seleccionadas

## Uso en la aplicación

1. Buscar proyectos por región, año de presentación y/o nombre. Seleccionar tipo EIA si se desea.
2. Marcar las casillas RCA de las EIA o seleccionar todas las EIA de los resultados visibles. La selección se conserva entre búsquedas dentro del explorador. Máximo 100 expedientes por lote.
3. Pulsar «Extraer descripción, impactos, PAS y región». No necesita área del mapa ni comuna.
4. Consultar el progreso por proyecto y las RCA guardadas recientes. Abrir los apartados, revisar las citas por página y descargar JSON u original PDF.

## Qué se conserva

- Ficha oficial EIA, obtenida nuevamente en la capa 1 del SEA; el servidor no acepta URLs ni atributos del cliente como fuente.
- Índice oficial de evaluación y fila que identifica la resolución. Se admiten enlaces de firma sin extensión PDF y visores HTML documentales, con dominios y redirecciones restringidos.
- PDF original, versión, SHA-256, URL final y referencia al índice. Las notificaciones de RCA no se toman como la resolución.
- Todas las páginas: texto nativo original y bloques de lectura, con tablas y OCR cuando corresponde. Los apartados son considerandos completos detectados mecánicamente, sin un resumen generado.
- Descripción del proyecto, efectos/impactos, medidas/seguimiento y PAS, con página, bloque, offsets UTF-16 y huella de cada cita. Si el apartado no se reconoce, se informa y permanece disponible la RCA completa.
- Región de la ficha oficial, identificada como tal, y menciones literales a regiones en la RCA para contrastarla. Una mención a una región no se convierte automáticamente en ubicación del proyecto.
- Menciones PAS explícitas o artículos del RSEIA reconocibles dentro del apartado PAS. Las referencias a artículos del Código Civil, Sanitario o de Aguas no se identifican automáticamente como PAS. Se conserva su contexto completo en el apartado original.

PAS significa Permiso Ambiental Sectorial. Una mención, condición o conformidad ambiental no acredita por sí sola su otorgamiento sectorial final. Negaciones, condiciones y referencias se conservan; el estado es NO_DETERMINADO y la revisión humana permanece pendiente. No se conectó una LLM ni se generaron embeddings.

## OCR, cobertura y límites

- Tesseract local en español e inglés. También detecta páginas con una imagen grande y sólo un pie/encabezado digital corto.
- Extracción versionada v2; las preparaciones anteriores se conservan. PDFs de hasta 50 MiB y 5000 páginas. Lotes de 10 páginas para la preparación completa, sin el recorte inicial de 25 páginas del piloto general.
- Se reutilizan rangos ya preparados de la misma versión y algoritmo. No se corta la RCA al llegar al límite: si lo excede o falla la extracción se registra un error.
- Páginas sin texto, OCR fallido y baja confianza quedan indicadas. Procesar todas las páginas es cobertura mecánica; no certifica comprensión de mapas, diagramas, tablas complejas ni corrección del OCR.
- El texto corresponde a la RCA. Anexos, adendas y documentos citados por ella requieren su propia adquisición. Un expediente sin RCA localizable se informa como SIN_RCA_LOCALIZADA, sin inventar datos.
- Los fallos de una EIA no detienen las restantes. La tarea guarda resultados parciales por proyecto; tras un reinicio se informa interrupción y puede enviarse nuevamente la selección, reutilizando los PDFs preparados.

## Almacenamiento y API

- `datos_rca_extraccion`: resultados inmutables por versión, algoritmo y huella de JSON canónico. Se verifican las citas y la referencia al original antes de exportar.
- Evidencias PAS compatibles con el esquema existente `prep:<id>:<bloque>`; sus citas mantienen el enlace a la preparación estructurada.
- `POST /api/datos/rca/lotes` con `{"expedientes":["2160981537"]}` devuelve el identificador de tarea.
- `GET /api/datos/tareas/{id}`: progreso y resultado del lote, incluidos errores y ausencia de RCA.
- `GET /api/datos/rca`: las últimas 100 extracciones para consultar el historial.
- `GET /api/datos/rca/extracciones/{id}` y `/exportar-json`: resultado, texto completo y evidencia.
- `GET /api/datos/documentos/{id}/original?version={version}`: bytes originales preservados.

## Verificación

Pruebas de selección y validación EIA, extracción entre páginas, citas UTF-16 y hashes, negaciones de permisos, distinción de artículos de otras leyes, aislamiento de errores por proyecto, cobertura hasta más de 600 páginas y OCR real. Compilación TypeScript y construcción de los servicios Docker.

Prueba pública real: EIA Parque Eólico Cuatro Vientos, expediente 2160981537. RCA de 225 páginas, todas procesadas; descripción detectada en páginas 2–26 y PAS en 41–96. El PDF es digital, con 0 páginas OCR. Se contrastaron páginas renderizadas con el contenido. La prueba adicional de escaneo con pie digital sí activó OCR y recuperó la referencia PAS 140. Estos ejemplos no constituyen una validación humana integral de la resolución.

No se realizó una comprobación visual de la aplicación en el navegador; la compilación y los endpoints se verificaron directamente.

Resultado final comprobado: 225/225 páginas; 9 artículos PAS distintos identificados (132, 138, 140, 142, 146, 148, 149, 156 y 160), como menciones documentales pendientes de revisión de aplicabilidad. JSON de ejemplo en `output/rca/2026-10-21/rca-cuatro-vientos.json`; extracción #2, tarea #68. El original descargado desde la base coincide por SHA-256 con el PDF oficial. La primera extracción de prueba queda conservada como historial del algoritmo anterior, no debe usarse como conjunto curado.

## Descarga en PDF simple

Además del JSON y de la RCA original, los resultados, el historial y el detalle de una extracción permiten descargar un «PDF simple». Es una copia de lectura de la descripción, impactos, medidas/seguimiento y PAS completos detectados, con región de la ficha, artículos mencionados, referencias a las páginas originales, advertencias de OCR y procedencia. No es un resumen generado por una LLM ni reemplaza el documento oficial.

El informe se pagina automáticamente y embebe fuentes libres DejaVu para conservar tildes, ñ y otros caracteres. Los símbolos sin representación en la fuente se muestran con su código Unicode explícito en vez de omitirse. Los apartados que no se pudieron delimitar y los problemas de legibilidad siguen indicados. Se genera desde la extracción ya guardada y verificada, sin repetir la descarga ni el OCR de la RCA.

Endpoint: `GET /api/datos/rca/extracciones/{id}/exportar-pdf`, respuesta `application/pdf`, archivo adjunto `rca-{id}-simple.pdf`.

Verificación del PDF simple: descarga real de la extracción #2, 111 páginas de informe. Se contrastaron los 573 fragmentos de los tres apartados con el texto del PDF, sin faltantes, y se revisaron páginas renderizadas. La batería de backend pasó 51 pruebas; la compilación del frontend también pasó. Ejemplo descargable en `output/pdf/rca-cuatro-vientos-simple.pdf`.

## Comprobación con escaneos reales (22 de octubre de 2026)

Se localizaron tres EIA históricas en la capa oficial y sus RCA originales en el índice de evaluación del SEA: Extracción de Áridos Pozo de Colina (expediente 1061, 18 páginas), Recuperación de Suelos Pozo Las Acacias (1106, 28 páginas) y modificación del plan regulador de Peñalolén Parque Cousiño Macul (1994, 20 páginas). Se comprobó que las 66 páginas originales no tienen texto extraíble. No se rasterizó un PDF digital para simular estos casos.

La primera prueba detectó problemas que no aparecían en la RCA digital moderna: numeraciones separadas del párrafo por el orden del OCR, encabezados sin ordinal, descripción formulada como «el proyecto consiste» y resoluciones que sólo se identifican como calificación ambiental en su parte resolutiva. Las versiones nuevas conservan las líneas reconocidas por Tesseract, reúnen numeraciones del margen con su texto y preservan también la salida original del motor. Se mantienen las columnas reales. El detector de apartados reconoce estos formatos históricos y conserva la diferencia entre una referencia general a permisos y las disposiciones específicas con artículo. Se añadió el reconocimiento explícito de D.S. 30/97 cuando está escrito en la cita.

El OCR queda versionado como v4 y la extracción de apartados como v6; los resultados anteriores se conservan para auditoría. Las verificaciones de huella JSON canónico siguen aplicándose también a las extracciones v2. La aplicación muestra los campos sin delimitar junto a la cobertura de páginas, para que una lectura completa no aparente una clasificación completa.

La validación final, originales y JSON por proyecto se guardan en `output/ocr-rca/2026-10-22/`. El OCR no certifica exactitud: en Colina se observó m³ leído como m*, y Cousiño Macul incluye un plano girado de baja confianza. Se conservan las citas y los originales; esos casos requieren revisión, sin reemplazar ni completar datos por suposición.

Resultado final de la comprobación con escaneos: 66/66 páginas OCR y descripción, impactos, PAS y región conservados en los tres casos. Cousiño Macul declara expresamente que no requiere PAS; se preservó esa negación. La página PDF 20 es un plano girado que mantiene alerta de baja confianza. Informe detallado: `output/ocr-rca/2026-10-22/verificacion.md`; resultados finales de la tarea #75, extracciones #18, #19 y #20.

# Recuperación de datos y revisión PDF → JSON para LLM

Fecha: 19 de octubre de 2026.

## Resultado de la recuperación

El problema era la conexión a dos instalaciones distintas, no un filtro por
perfil de usuario. La base `mundus` del PostgreSQL 18 local, con el usuario
`postgres`, contiene el corpus completo. La base anterior de Docker 17 tenía
93 títulos importados y ningún PDF ni fragmento.

Se creó un respaldo de la base original y otro del catálogo de Docker. El corpus
completo se restauró en **un volumen nuevo de PostgreSQL 18**, con el usuario y
contraseña facilitados en `.env`. La base original se consultó en solo lectura.
El volumen anterior de Docker 17 también se conserva.

| Acceso | Dirección |
| --- | --- |
| Aplicación con los datos recuperados | http://localhost:8080/app/ |
| PostgreSQL original del equipo | localhost:5432 / mundus / postgres |
| Copia de PostgreSQL en Docker | localhost:5433 / mundus / postgres |

La contraseña está únicamente en la configuración local. Las dos bases son
independientes: los cambios posteriores no se replican entre ellas.

La comparación posterior de catálogo, JSON original, páginas y hashes de
fragmentos coincidió entre origen y copia. Los 93 binarios coinciden con sus
SHA-256 almacenados. Evidencia: `output/llm/recuperacion-verificada.json`.

Respaldos conservados y excluidos de Git:

- `.validation/backups/mundus-original-2026-10-19.dump` (493.168.291 bytes).
- `.validation/backups/mundus-docker17-antes.dump`.
- `.validation/backups/env-docker17.privado` para recuperar la configuración previa.

## Estado del corpus

Se comprobaron automáticamente todas las versiones actuales, sus páginas y sus
fragmentos. Se contrastaron visualmente tres páginas de dos PDF: la portada de
GUIA/3 y las páginas PDF 21 y 28 de GUIA/26. No se revisaron visualmente las 6.348 páginas.

| Comprobación | Resultado |
| --- | ---: |
| PDF actuales | 93 |
| Páginas preparadas | 6.348 |
| Fragmentos | 11.229 |
| PDF con hash incorrecto | 0 |
| Páginas ausentes o fuera de secuencia en el JSON | 0 |
| Inconsistencias de hash original o de fragmento | 0 |
| Fragmentos con offsets incorrectos o huecos de cobertura de texto | 0 |
| Fragmentos que exceden el límite de 1.600 unidades UTF-16 | 0 |
| Páginas con `SIN_TEXTO` | 244 |
| Páginas con `TEXTO_ESCASO` | 350 |
| Páginas con `CARACTER_REEMPLAZO` | 3 |

Las tres páginas con caracteres de reemplazo son GUIA/44 páginas PDF 22 y 61,
y GUIA/63 página PDF 52. Deben contrastarse con el documento; no se sustituyeron
símbolos mediante conjeturas.

Los patrones textuales encontraron 629 páginas que mencionan tablas/cuadros
numerados y 113 con signos compatibles con fórmulas. Son candidatos de revisión,
no un recuento validado de tablas o ecuaciones. La auditoría también detectó
algunas líneas repetidas que pueden ser encabezados. No se eliminaron sin revisión.

## Hallazgos que afectan a una LLM

1. **Orden de lectura en columnas.** En GUIA/26, página PDF 21 (numerada 19 en el
   documento), `setSortByPosition(true)` combina líneas de la columna izquierda
   con las de la derecha. El texto puede parecer fluido y superar todas las
   verificaciones de hashes, aunque la secuencia de las ideas sea incorrecta.
2. **Tablas sin relaciones estructuradas.** En la página PDF 28 del mismo
   documento hay una tabla con varios niveles de cabeceras, unidades y
   referencias. El JSON conserva texto y valores, pero no una matriz de celdas
   que vincule inequívocamente cada número a su fila y columna.
3. **Fórmulas y notación.** La fórmula de la página PDF 21 se convierte en texto
   lineal. Fracciones, subíndices y exponentes pueden quedar ambiguos. No conviene
   interpretar una ecuación solo desde ese texto sin cotejarla con el PDF.
4. **Páginas sin texto.** La portada de GUIA/3 tiene un título visible en la imagen,
   aunque el texto extraído está vacío. `SIN_TEXTO` no equivale a página vacía ni
   demuestra por sí solo que sea necesario OCR en todas las 244 páginas.
5. **Alertas heurísticas limitadas.** Los 5 documentos en estado `LISTO` solo
   superaron comprobaciones de texto. Ese estado no detecta una lectura mezclada
   de columnas ni certifica fidelidad de tablas, imágenes o mapas.
6. **Limpieza antigua destructiva.** Los endpoints históricos del extractor
   unían renglones, eliminaban números aislados, unían palabras con guiones y
   convertían numeraciones en títulos Markdown. Ese tratamiento puede alterar
   información técnica y jurídica. Era distinto de la preparación conservadora
   utilizada para el catálogo almacenado.

La documentación de [PDFBox sobre orden de extracción](https://pdfbox.apache.org/2.0/faq.html)
explica que el PDF es un formato gráfico y no exige un orden lógico del texto.
Ordenar por posición no equivale a reconstruir columnas o tablas.

## Cambios implementados

- Los endpoints de PDF local y remoto usan ahora el mismo `SeaPdfTextoExtractor`
  que la ingesta. Comparten permisos de extracción y límite de páginas.
- Se retiraron las expresiones regulares que inventaban encabezados, borraban
  números o unían palabras. La salida mantiene `texto_original` y una limpieza
  conservadora en `texto`; conserva saltos y numeraciones.
- El contrato `mundus-pdf-json-v2` añade SHA-256 del PDF, alertas por página,
  información de motor/versión y declaraciones explícitas de ausencia de OCR y
  de validación de estructura visual. Las nuevas ingestas también registran el
  motor y método de extracción.
- Se agregó **Exportar JSON** en Biblioteca SEA y el endpoint
  `GET /api/guias/preparacion/documentos/{tipo}/{id}/exportar-json`.
- La exportación usa una transacción de lectura consistente e incluye documento,
  versión, URL y SHA-256, metadatos, texto original/limpio, páginas y fragmentos.
  Las versiones antiguas sin metadatos de extracción se identifican como
  `NO_REGISTRADO_EN_LA_VERSION_ORIGINAL`, sin atribuirles una versión inventada.
- Cada fragmento tiene un identificador que incluye documento, hash del PDF,
  algoritmo y orden, además de alertas de su página. Los offsets usan **UTF-16**,
  comienzan en cero y el final es exclusivo, sobre `texto_limpio`; los hashes de
  texto usan UTF-8. Esto evita confundir caracteres, bytes y tokens.
- El exportador rechaza una página cuyo texto original no coincida con su hash,
  o un fragmento cuyo texto/hash/offsets no coincidan con la página.
- `validado_para_llm=false` deja explícito que la exportación no constituye una
  aprobación semántica del corpus. No se eliminaron los contenidos con alertas;
  se conservan para decidir su tratamiento de forma trazable.

No se reescribieron los PDF ni el JSON bruto existentes y no se reprocesó el
corpus para ocultar sus problemas de estructura.

## Verificación de los cambios

- **21 pruebas Java aprobadas**, sin fallos ni omisiones, con Java 17 y PostgreSQL 18 aislado.
- Build de React/TypeScript y reconstrucción/arranque de los contenedores correctos.
- Se descargaron y comprobaron las exportaciones de **los 93 documentos**, con
  sus 6.348 páginas y 11.229 fragmentos. Todos los hashes y offsets coinciden.
- Se probó el endpoint de PDF local con el PDF real GUIA/26: devolvió sus 89
  páginas, texto original y `estructura_visual_validada=false`.
- La comparación de base original y copia corroboró los datos recuperados.

Los archivos de ejemplo y evidencia están en `output/llm/`:

- `guia-26-ejemplo.json`: exportación de un documento completo para inspeccionar el contrato.
- `resumen-validacion.json`: resultado de comprobar las 93 exportaciones.
- `auditoria-corpus-original.json`: alertas e integridad del corpus anterior.
- `recuperacion-verificada.json`: comparación de origen y copia.

## Tratamiento recomendado antes de alimentar una LLM

El corpus tiene una buena base de trazabilidad, pero **no está validado para
incorporarlo indiscriminadamente a una LLM**.

1. Clasificar páginas: texto sencillo, columnas, tablas, fórmulas, imágenes/mapas
   y páginas sin texto. Las alertas de caracteres son solo una parte del control.
2. Incorporar extracción que reconozca el diseño para reconstruir bloques y su
   orden de lectura. Conservar coordenadas y página de origen. Validar también
   encabezados, notas al pie y continuidad entre páginas.
3. Aplicar OCR a las páginas que lo necesiten, en una representación derivada con
   motor, versión y procedencia. Mantener el original y medir calidad sobre muestras.
4. Extraer tablas con filas, columnas, cabeceras y unidades; conservar la imagen
   de referencia. Revisar fórmulas con un tratamiento adecuado a su notación.
5. Volver a fragmentar sobre el texto corregido y versionado, preservando citas,
   vigencia documental y la relación con el PDF. El límite actual es de caracteres
   UTF-16, no de tokens del modelo; debe medirse con el tokenizador elegido.
6. Para consultar estas guías, usar recuperación de contexto con citas (RAG).
   El JSON de extracción por sí solo no es un conjunto listo para entrenamiento.
   Mantener el contexto documental separado de las instrucciones del sistema.
7. Evaluar recuperación y respuestas sobre preguntas de referencia, comprobando
   evidencia, cifras/unidades, citas, vigencia y comportamiento cuando falte información.

Actualización del 20 de octubre de 2026: se implementaron preparación derivada con
OCR local, bloques con coordenadas, reconstrucción heurística de columnas, tablas
en matriz y un piloto de expedientes públicos. Ver `PREPARACION_DATOS.md` y
`output/preparacion/resumen-validacion.json`. Se mantiene íntegro el corpus
anterior. Esta etapa no incorpora embeddings ni llamadas a modelos. La mejora
estructural se probó sobre muestras y el piloto; no certifica las 6.348 páginas.

# Operación de datos sin frontend

> La continuación con lecturas documentales, requisitos, proyectos normalizados
> y casos de evaluación está en [CURACION_DATOS.md](CURACION_DATOS.md).

Actualización: 20 de octubre de 2026. El frontend se conserva como demostración
y visor de administración. La preparación, PostgreSQL y las exportaciones no
dependen de él. No hay LLM conectada ni embeddings generados.

## Levantar los servicios

Desde esta carpeta, con Docker Desktop iniciado y `.env` configurado:

```powershell
docker compose up --build -d --wait backend
```

Este comando levanta backend, PostgreSQL y preparador. La API está en
`http://127.0.0.1:8081`; PostgreSQL, en `127.0.0.1:5433`. Las credenciales
se toman de `.env`. No se modifica la instalación local de PostgreSQL en 5432.
Para iniciar también la demostración en `http://localhost:8080/app/`:

```powershell
docker compose up --build -d --wait
```

Si el frontend ya está en ejecución, puede detenerse por separado con
`docker compose stop frontend`. Los datos permanecen en el volumen de PostgreSQL.
No eliminar ese volumen para reiniciar servicios.

## Preparar y exportar

Se requiere Python 3.11 o posterior para estos comandos. La herramienta de
administración utiliza la biblioteca estándar; la extracción PDF/OCR ocurre
dentro del servicio preparador de Docker.

```powershell
python Preparador/datos.py descargar --fuente SEIA --max-documentos 500
python Preparador/datos.py completar --max-pdf 30 --tipos RCA ICE PAS CERTIFICADO_PAS
python Preparador/datos.py matrices
python Preparador/datos.py exportar --salida output/ingesta/nuevo-cierre
python Preparador/datos.py verificar output/ingesta/nuevo-cierre
```

`--api URL` permite cambiar la API y debe ir antes del nombre de la operación.
`descargar` y `completar` aceptan `--proyectos ID1 ID2`. Sus informes se guardan
en `output/operaciones/`. Las operaciones usan tareas persistidas consultables
en `/api/datos/tareas/{id}`.

La descarga conserva los originales y descubre enlaces adicionales. El paso
`completar` procesa las páginas que faltan en los PDF seleccionados, en lotes de
50, reutilizando rangos ya preparados. El límite actual es 600 páginas por PDF.
La cobertura completa de páginas no certifica fidelidad de tablas, OCR o figuras.

Para un reintento acotado de documentos con error o espera vencida:

```powershell
python Preparador/datos.py descargar --fuente SNIFA --max-documentos 30 --reintentar-errores
```

El backend respeta `Retry-After` ante HTTP 429 y conserva la espera por portal
en PostgreSQL. La herramienta consulta `/api/datos/fuentes`, omite portales en
espera y detiene el lote si aparece un nuevo límite. No hay un reintento infinito
ni un proceso programado. Los errores 404, archivos mayores de 50 MiB y formatos
sin extractor requieren tratamiento específico.

## Contrato portable

El cierre está en `output/ingesta/2026-10-20-final/`:

| Archivo | Contenido |
| --- | --- |
| `manifest.json` | Versionado, conteos, SHA-256, estado de fuentes y límites |
| `documentos.jsonl` | Procedencia completa de cada original y versión |
| `fragmentos.jsonl` | Texto candidato con cita, página/bloque, offsets UTF-16 y alertas |
| `relaciones.jsonl` | Evidencia proyecto → artículo PAS → referencias de guías |
| `secciones_pas.jsonl` | Capítulos literales de guías PAS, con citas y páginas |
| `excluidos.jsonl` | Texto apartado por navegación, relación no verificada u otras alertas |
| `cobertura.jsonl` | Estados de documentos y cobertura de páginas por proyecto |

Cada fragmento referencia un original identificado por SHA-256. Los metadatos
completos se guardan una vez y las citas conservan la referencia. Los originales
binarios permanecen en PostgreSQL; este paquete contiene texto y procedencia.
La biblioteca usa su extracción NFC anterior, identificada como
`NATIVO_NFC_LEGADO`, con advertencia de estructura visual sin validar.

La carpeta de salida debe ser nueva o estar vacía. `manifest.json` se escribe al
final; una carpeta que solo tenga `.tmp` es una exportación incompleta. Los
paquetes anteriores se conservan. El verificador funciona sin API ni conexión
a PostgreSQL y comprueba checksums, conteos, referencias, hashes de texto y
longitudes UTF-16. Esto verifica integridad, no exactitud jurídica o semántica.

## Estado y trabajo pendiente

Hay 7 proyectos y 642 enlaces registrados: 530 documentos en estado descargado,
42 con el original guardado pero pendientes de formato, 38 con error, 27 aplazados
por la fuente y 5 excluidos por navegación. No hay enlaces en estado `PENDIENTE`,
pero los expedientes siguen incompletos. Los 530 incluyen HTML y PDF; no son
530 PDF completamente extraídos.

Se completó la cobertura de páginas de 8 PDF prioritarios de RCA, ICE y PAS.
El paquete registra 10 PDF con cobertura completa en total, sumando 853 páginas.
Las 30 preparaciones estructuradas almacenadas suman 912 páginas procesadas,
incluidas muestras y rangos; no equivalen al total de páginas de los expedientes.
Se registraron 237 menciones literales de PAS. Las matrices contienen 30 filas
y referencias a 16 guías PAS, con 77 capítulos extraídos.

Una mención no demuestra que un permiso se haya utilizado, otorgado o requerido.
El siguiente trabajo de datos consiste en verificar por expediente las
resoluciones y su vigencia, distinguir solicitado/aplicable/otorgado/no aplicable,
y contrastar las condiciones de cada permiso con su guía y normativa temporal.
Las referencias de reglamento desconocido son candidatas; no se equiparan
automáticamente artículos de DS 95 y DS 40. La relación de la unidad SNIFA con
el expediente sigue marcada como no verificada y su texto se aparta.

Quedan además formatos ZIP/otros, enlaces fallidos y PDF sin extraer, revisión
humana del OCR/tablas y la cobertura de permisos ajenos a los PAS ambientales.
Todos los registros conservan `validado_para_llm=false`. El paquete prepara
la futura recuperación de evidencia; todavía no es una base de respuestas
validadas sobre qué permisos requiere cualquier proyecto.

## Verificación de esta etapa

35 pruebas Java pasaron, incluyendo PostgreSQL real, cobertura de páginas,
procedencia del corpus y espera de fuentes. Las 10 pruebas Python pasaron dentro
del contenedor con Tesseract, incluido OCR real, tablas, offsets, integridad portable
y manejo de límites. El paquete final pasó además su verificación offline con una
URL de API deliberadamente inaccesible: 6 archivos JSONL, 25.082 registros y
70.617.512 bytes. Son 23.307 fragmentos candidatos y 996 fragmentos apartados.
`output/operaciones/cierre-datos.json` resume la cobertura y el estado del cierre.
Los informes de etapas anteriores en `PREPARACION_DATOS.md`, `MATRIZ_PERMISOS.md`
y `output/preparacion/` son históricos; el manifiesto del cierre contiene los
conteos de esta exportación.

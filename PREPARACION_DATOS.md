# Preparación de datos y piloto de Providencia

> Este informe describe la primera etapa del piloto. La continuación sin frontend,
> los conteos nuevos y el paquete portable están en [OPERACION_DATOS.md](OPERACION_DATOS.md).

Implementado y verificado el 20 de octubre de 2026. No se conectó ninguna LLM,
no se generaron embeddings y no se envió el corpus a servicios de inteligencia
artificial. PostgreSQL conserva los originales y las representaciones derivadas.

## Usar la aplicación

Ejecutar desde esta carpeta:

```powershell
docker compose up --build -d --wait
```

Abrir http://localhost:8080/app/ y entrar a **Preparación de datos**.

- Elegir un expediente para consultar documentos, estado de descarga y citas de PAS.
- Exportar el expediente o cada preparación PDF como JSON.
- Continuar las descargas pendientes, eligiendo todas las fuentes, SEIA o SNIFA.
- Preparar otros rangos de un PDF: hasta 100 páginas por tarea, máximo página 600.
- Consultar bloques, tablas y texto nativo original con **Ver bloques**.
- Usar **Revisar formatos descargados** para reconocer HTML entregado con tipo
  genérico y volver a indexar los HTML ya guardados, sin descargarlos de nuevo.

En **Explorador de proyectos**, el botón de Clínica Santa María prepara el área
de búsqueda. Después de buscar, seleccionar un proyecto y usar **Preparar este
proyecto**. La preparación admite áreas de hasta 0,15 grados por lado y contrasta
la comuna declarada. La búsqueda visual puede tener un límite de resultados;
la ingesta vuelve a consultar ambas capas con paginación ordenada por OBJECTID.

## Zona y selección del piloto

Rectángulo WGS84: longitud -70,6391 a -70,6175 y latitud -33,4416 a -33,4236,
aproximadamente 2 × 2 km alrededor de Clínica Santa María. Se filtró por
Providencia. Los puntos oficiales no representan la huella del proyecto ni su
área de influencia; deben contrastarse con la descripción y planos.

| Expediente | Proyecto | Estado observado en SEA |
| --- | --- | --- |
| 2132014586 | Ampliación Clínica Santa María, Edificio E | Desistido |
| 199362 | Edificio Providencia 435 | Aprobado |
| 985528 | Proyecto Inmobiliario Santa María 120 | Aprobado |
| 2594 | Ampliación y Remodelación Edificios TVN | Aprobado |
| 2162942393 | Instituto Nacional de Neurocirugía | Aprobado |
| 2130931412 | Reposición Hospital del Salvador e Instituto Nacional de Geriatría | Aprobado |

Son seis evaluaciones independientes, identificadas por ID. No se agruparon
ingresos históricos por similitud de nombre. El presupuesto inicial fue de ocho
documentos por proyecto y páginas 1–25 por PDF; índices y fichas se guardaron
además. TVN solo presentó tres enlaces documentales en el índice observado.
Se amplió la muestra de SNIFA con ocho documentos y hasta diez páginas por PDF.

## Resultado verificado

Los números de esta sección corresponden al piloto inicial. La base se amplió
posteriormente y ahora incluye matrices proyecto–PAS–guía. Ver
`MATRIZ_PERMISOS.md` para el estado más reciente y los JSON de verificación,
que se regeneran al ejecutar los validadores.

La evidencia reproducible está en `output/preparacion/resumen-validacion.json`:

- Seis proyectos; 507 enlaces registrados, de los cuales cinco de navegación
  general quedaron excluidos del contexto exportable y 440 siguen pendientes.
- 62 documentos originales útiles descargados y verificados por SHA-256.
- Diez preparaciones PDF que cubren 157 páginas: siete con OCR y siete con
  columnas detectadas. Son rangos de muestra, no todo el corpus.
- 145 tablas candidatas, 1.081 fragmentos PDF y 2.417 fragmentos HTML.
- 51 menciones a PAS con cita literal, hash y offsets comprobados. No equivalen
  a 51 permisos distintos ni a permisos otorgados.
- Cero errores de descarga registrados al cerrar el piloto. Las tareas terminaron
  con alertas porque la cobertura y la validación humana siguen pendientes.

El corpus anterior sigue intacto: 93 PDF, 6.348 páginas y 11.229 fragmentos.
La comparación contra PostgreSQL original del puerto 5432 volvió a coincidir
en contenido y hashes; no se encontraron PDF con checksum incorrecto.
La preparación nueva está en tablas `datos_*` de la copia Docker del puerto 5433.
La prueba de esa comparación está en `output/llm/recuperacion-verificada.json`.
Existe un respaldo previo al piloto en `.validation/backups/`.

## Fuentes y permisos

Se consultan el catálogo geográfico ArcGIS, la ficha principal y el índice
documental público de SEIA. Se preservan atributos originales, fechas de
observación, filas del índice, URLs y versiones físicas. La clasificación
DIA/EIA, RCA, ICE, PAS, adenda y anexos es una ayuda automática para priorizar.
Encontrar un documento llamado RCA no permite sustituir el estado actual de
una evaluación ni afirmar que una autorización esté vigente.

SNIFA se incorporó como fuente complementaria para la unidad fiscalizable 12075,
Clínica Santa María, incluyendo fichas de fiscalización, procedimiento
sancionatorio y un PDF de reporte. La asociación con el establecimiento es una
coincidencia por verificar; **no se atribuyen automáticamente sus instrumentos al
expediente 2132014586**. Este aviso se conserva también en los enlaces derivados.
Los menús y listados generales de SNIFA se excluyen de las exportaciones del proyecto.

Cada evidencia de PAS mantiene `estado=NO_DETERMINADO`, `validado_humano=false`,
versión documental, página PDF o HTML, bloque, cita y hash. El reglamento solo
se registra si aparece expresamente en el contexto literal; no se deduce por
el número de artículo. No se interpreta otorgamiento, aplicabilidad ni ausencia
de permisos. Si no hay menciones, no significa que el proyecto carezca de permisos.

Esto no garantiza toda la información gubernamental: los permisos municipales,
sanitarios u otros registros sectoriales que no figuren en las fuentes observadas
requieren conectores y conciliación propios. Los formatos ZIP/DOC/XLS y enlaces
no admitidos no se convierten silenciosamente en texto; se conserva lo descargado
y se marca `PENDIENTE_FORMATO` cuando corresponda.

## Contrato y controles de calidad

`Preparador` usa pdfplumber 0.11.9, pypdfium2 5.14.0, Pillow 12.3.0 y Tesseract
5.3.0 con español e inglés, localmente. Las imágenes Docker utilizadas están
identificadas en `output/preparacion/imagenes-docker.txt`.

La salida PDF incluye texto nativo, texto en orden de lectura propuesto, bloques,
coordenadas, palabras, matriz y coordenadas de celdas cuando se detectan tablas,
OCR separado con confianza y alertas, y fragmentos con citas exactas. Las
coordenadas están en puntos PDF desde la esquina superior izquierda.
Los offsets son UTF-16 con fin exclusivo, sobre el texto de cada bloque;
los hashes de texto son SHA-256 sobre UTF-8. HTML usa el texto completo versionado,
sin inventar números de página. El límite de 1.600 caracteres no es un límite
de tokens de una futura LLM.

Antes de guardar y exportar se verifican los hashes, los rangos, la cobertura
de fragmentos y las citas. Una exportación con evidencia alterada se rechaza.
Los originales se deduplican por documento y checksum; una nueva versión no
reemplaza sus bytes anteriores. Las procedencias repetidas quedan en
`metadatos.indices_observados`. Una cola acotada procesa un documento a la vez y
registra tareas interrumpidas después de reinicios. Se permite reanudar usando
los originales y preparaciones ya terminados.

La revisión visual de GUIA/26, páginas PDF 21–28, permitió corregir la mezcla de
columnas con líneas desalineadas y comprobar una tabla. Las fórmulas permanecen
como candidatas con alerta: no se reconstruye su semántica matemática.
En la portada de GUIA/3 el OCR recuperó el título, pero también ruido de la
ilustración; su confianza de 69,96 activó `OCR_BAJA_CONFIANZA`. Debe revisarse.

**Las exportaciones mantienen `validado_para_llm=false` y validación humana
pendiente.** Falta completar documentos y rangos, revisar OCR/tablas/fórmulas,
interpretar planos e imágenes, confirmar identidad y vigencia de instrumentos y
verificar citas y cifras con muestras representativas. La integridad mecánica
comprobada no certifica fidelidad visual ni significado.

## API y reproducción de comprobaciones

Rutas principales:

| Operación | Ruta |
| --- | --- |
| Resumen / proyectos / tareas | `GET /api/datos/resumen`, `/proyectos`, `/tareas` |
| Iniciar selección de hasta diez expedientes | `POST /api/datos/pilotos` |
| Continuar un expediente | `POST /api/datos/proyectos/{id}/continuar?documentos=8&paginas=25&fuente=SEIA` |
| Reindexar HTML almacenados | `POST /api/datos/formatos/revisar` |
| Preparar una guía | `POST /api/datos/preparaciones/guias/GUIA/{id}?desde=1&hasta=25` |
| Preparar documento de expediente | `POST /api/datos/documentos/{id}/preparar?desde=1&hasta=25` |
| Exportar expediente | `GET /api/datos/proyectos/{id}/exportar-json` |
| Consultar/exportar preparación | `GET /api/datos/preparaciones/{id}` o `/{id}/exportar-json` |
| Descargar versión original | `GET /api/datos/documentos/{id}/original?version={version_id}` |

Las peticiones POST devuelven `tarea_id`; consultar su estado en `/api/datos/tareas/{id}`.
Los documentos originales se sirven como adjuntos; no se ejecuta HTML externo.
La descarga usa HTTPS y dominios oficiales permitidos, valida cada redirección
y limita bytes y tiempo. El preparador solo es accesible dentro de Docker.

Se aprobaron 28 pruebas Java con PostgreSQL aislado y cinco pruebas Python,
incluyendo OCR real dentro de Docker. React/TypeScript compiló y los cuatro
servicios quedaron saludables. Se verificó la aplicación por API; la herramienta
de navegador rechazó el acceso a la interfaz por su política de URL y no se pudo
hacer una inspección visual de la nueva vista.

```powershell
docker compose -p mundus-tests -f compose.yaml -f compose.test.yaml run --rm tests
docker compose -p mundus-tests -f compose.yaml -f compose.test.yaml down
docker compose cp Preparador/tests/. preparador:/app/tests
docker compose exec -T preparador python -m unittest discover -s tests -v
python Preparador/validar_piloto.py
```

La última orden verifica nuevamente originales, fragmentos y evidencias y
regenera los seis JSON, las muestras del catálogo y el resumen en
`output/preparacion/`. Requiere la aplicación en el puerto 8080 y solo usa la
biblioteca estándar de Python. Las comprobaciones funcionales no invocan LLM.

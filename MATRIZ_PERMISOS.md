# Estado de los datos: proyecto, permiso y requisitos

> Los conteos de este informe corresponden a la etapa inicial de matrices. El
> cierre posterior y su operación sin frontend están en [OPERACION_DATOS.md](OPERACION_DATOS.md).

Actualización del 20 de octubre de 2026. Esta etapa prepara información documental.
No utiliza LLM, embeddings ni genera decisiones de aplicabilidad de permisos.

## Qué estaba preparado

1. **Biblioteca:** 93 PDF del catálogo SEA, conservados como originales y como
   JSON con texto por página, metadatos, alertas y fragmentos. Suman 6.348 páginas.
   La extracción básica cubre el catálogo; el tratamiento de OCR, columnas y
   tablas se ha aplicado a muestras, no a todas las páginas.
2. **Proyectos:** el piloto original contenía seis expedientes cerca de Clínica
   Santa María. La base actual tiene siete proyectos registrados. Conserva sus
   fichas, ubicación declarada, estado y enlaces a documentos oficiales.
3. **Documentación de proyectos:** actualmente hay 107 originales útiles
   descargados y 400 enlaces pendientes. Hay 14 preparaciones PDF estructuradas
   que cubren 218 páginas de muestra. Por tanto, no tenemos todos los expedientes
   completos ni todas las páginas ya revisadas.

Los números actuales pueden cambiar al continuar las descargas desde la app.
El resumen reproducible de este cierre está en
`output/preparacion/resumen-validacion.json`.

## Qué se preparó ahora

Se agregó una capa que conecta:

**Proyecto → evidencia de un PAS → guía de referencia → capítulos literales de
aplicabilidad, requisitos, contenidos técnicos y tramitación.**

- Se identificaron las 16 guías de trámite PAS del catálogo existente.
- Se recortaron 77 apartados directamente desde sus páginas preparadas.
  Conservan el texto completo del tramo, condiciones, recomendaciones, página,
  offsets UTF-16 y SHA-256. No son resúmenes generados ni una lista nueva de
  obligaciones interpretadas automáticamente.
- Se generaron matrices para los siete proyectos: 16 filas candidatas, 69
  evidencias de menciones a permisos y nueve referencias a guías.
- Las filas distinguen número de artículo y reglamento citado. Un reglamento
  desconocido no se mezcla con uno identificado. Las menciones del D.S. 95 no se
  vinculan automáticamente a guías del D.S. 40.
- Cada cita se contrastó con el texto de proyecto o la página de guía a la que
  hace referencia. La integridad de una cita no acredita una interpretación legal.

Las matrices son instantáneas versionadas en tablas nuevas `datos_guia_pas` y
`datos_matriz_proyecto`. Los PDF, JSON originales y evidencias anteriores se
conservan. El sistema verifica las citas y avisa cuando existen fuentes nuevas
desde la preparación de una matriz.

## Ejemplo de una conexión real

En el expediente **2130931412, Hospital del Salvador e Instituto Nacional de
Geriatría**, hay evidencias que mencionan el **PAS 140**. La matriz las conecta
con **GUIA/56** y sus capítulos de requisitos, aplicación, contenidos técnicos
y otorgamiento. El capítulo de contenidos técnicos comienza en la página PDF 20.
El archivo `output/matrices/matriz-2130931412.json` incluye ambas partes y sus citas.

Esto permite consultar qué dice el antecedente del proyecto y, por separado,
qué antecedentes describe la guía. **No demuestra que la edición 2024 de esa guía
se utilizara para evaluar un expediente anterior.** Tampoco demuestra que un
pronunciamiento ambiental favorable equivalga al permiso sectorial final.

La página oficial del SEA permite contrastar el catálogo de guías PAS:
https://www.sea.gob.cl/guias-para-los-permisos-ambientales-sectoriales-pas

## Lo que sigue pendiente

- Completar fuentes relevantes de los expedientes y sus rangos de páginas.
- Confirmar por permiso qué fue declarado aplicable, presentado, exigido,
  informado favorablemente u otorgado, con su documento y fecha.
- Revisar técnicamente condiciones y alcance de los requisitos. No convertir
  recomendaciones ni condiciones específicas en obligaciones universales.
- Resolver los casos sin guía vinculada. Se detectaron referencias al PAS 142
  sin una guía correspondiente en nuestro catálogo y al PAS 93 de un reglamento
  anterior. Se conservan como vacíos explícitos; no se inventa una equivalencia.
- Confirmar vigencia, edición y régimen temporal. Una guía actual puede servir
  de referencia técnica para una consulta nueva y ser posterior al caso histórico.
- Incorporar otras fuentes sectoriales o municipales cuando el objetivo las
  requiera. Esta matriz inicial se centra en PAS presentes en el contenido procesado.
- Revisar OCR, fórmulas, tablas y contexto. Ningún conjunto está certificado como
  listo para ingesta indiscriminada de una LLM.

`estado_permiso=NO_DETERMINADO` y `validacion_tecnica=false` permanecen explícitos.
Las etiquetas de lectura son indicios automáticos para revisión. Por ejemplo,
una cita que contiene un pronunciamiento conforme recibe una etiqueta que
advierte que no acredita otorgamiento sectorial; la frase podría referirse a
otro sujeto dentro del contexto. El estado aprobado del proyecto se conserva
por separado. La ausencia de menciones no demuestra ausencia de permisos.

## Dónde verlo

En http://localhost:8080/app/, abrir **Preparación de datos**:

1. El bloque inicial explica las capas de datos.
2. **Preparar / actualizar matrices de permisos** vuelve a generar las relaciones
   desde las fuentes disponibles, conservando las instantáneas anteriores.
3. Seleccionar un proyecto en la lista.
4. Abrir **Matriz proyecto → permiso → guía y requisitos**.
5. Expandir un PAS para consultar evidencias y capítulos de las guías o exportar JSON.

La matriz también forma parte de la exportación general del expediente, si ya
se preparó. Un aviso indica si necesita actualizarse tras incorporar documentos.

API:

- `POST /api/datos/matrices/preparar`: crea una tarea de preparación.
- `GET /api/datos/guias-pas`: índice de las guías PAS relacionadas.
- `GET /api/datos/guias-pas/{id}`: apartados literales y procedencia.
- `GET /api/datos/proyectos/{id}/matriz-permisos`: matriz guardada y aviso de actualización.
- `GET /api/datos/proyectos/{id}/matriz-permisos/exportar-json`: descarga de la matriz.

## Verificaciones y archivos

Se aprobaron **32 pruebas Java** con PostgreSQL aislado, incluyendo separación
de pronunciamiento y otorgamiento, rechazo de citas alteradas, condiciones
conservadas y detección de fuentes nuevas. React/TypeScript compiló y los cuatro
servicios Docker quedaron saludables. No se repitió una inspección visual de la
interfaz, cuyo acceso había sido rechazado por la herramienta de navegador.

`Preparador/validar_matrices.py` contrasta de forma independiente los 77 apartados
con las páginas de guías y las 69 citas con las fuentes de proyectos. La validación
de originales también verificó los 107 documentos descargados y los offsets de
los fragmentos. Los resultados están en:

- `output/matrices/resumen-validacion.json`
- `output/matrices/guias-pas-secciones.json`
- `output/matrices/matriz-{expediente_id}.json`
- `output/preparacion/resumen-validacion.json`

Para regenerar las verificaciones con la aplicación levantada:

```powershell
python Preparador/validar_matrices.py
python Preparador/validar_piloto.py
```

Las comprobaciones validan procedencia y consistencia mecánica. La aplicabilidad
al proyecto nuevo, la lista final de permisos y sus requisitos requieren análisis
y revisión técnica sobre información suficiente del proyecto.

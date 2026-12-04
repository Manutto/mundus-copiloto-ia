# Revisión documental antes de conectar una LLM

Cierre del 20 de octubre de 2026: `output/curacion/2026-10-20-final/`.
Complementa el paquete de extracción `output/ingesta/2026-10-20-final/`.
La lectura es asistida por Codex y está pendiente de validación técnica humana.
No modifica originales ni las matrices automáticas de PostgreSQL. Esta nueva
capa se entrega como JSONL para futura ingesta, independiente del frontend.
No se conectaron modelos ni se generaron embeddings.

## Archivos del cierre

| Archivo | Registros | Contenido |
| --- | ---: | --- |
| `proyectos_normalizados.jsonl` | 7 | Tipo, comuna declarada, fechas, punto referencial y vacíos |
| `menciones_normalizadas.jsonl` | 26 | Las 30 filas previas agrupadas solo por alias del mismo decreto y año |
| `permisos_revisados.jsonl` | 8 | Lectura documental, citas, condiciones y estado separado por dimensión |
| `requisitos_literales.jsonl` | 784 | Unidades que reconstruyen los 77 capítulos de 16 guías |
| `requisitos_revisados.jsonl` | 4 | Ejemplos PAS 132 y 140, con naturaleza y condiciones de uso |
| `casos_evaluacion.jsonl` | 20 | Preguntas, respuestas esperadas y referencias para revisión |
| `fuentes_complementarias.jsonl` | 3 | Dos fuentes municipales y una explicación oficial de certificados PAS |
| `cobertura_revision.jsonl` | 7 | Cobertura y pendientes por proyecto |

`manifest.json` vincula el paquete original, el SHA-256 del archivo de revisión,
los conteos y hashes de los ocho archivos. La versión anterior de trabajo en
`output/curacion/2026-10-20/` es histórica; usar el cierre terminado en `-final`.

## Lectura de los permisos

Los registros separan `aplicabilidad`, `presentacion`, `pronunciamiento`,
`certificacion_ambiental` y `otorgamiento_sectorial`. No se acreditó un acto
sectorial final en las fuentes seleccionadas; esto no demuestra que no exista.

- **Neurocirugía:** se revisaron PAS 132, 140 y 142. Para PAS 132 se conservan
  la declaración general de cumplimiento de la RCA, las observaciones del CMN
  y las condiciones de caracterización y rescate. No se reduce a “otorgado”.
  El encabezado del apartado PAS 142 se conserva como posible inconsistencia
  de la fuente que requiere contraste normativo.
- **Clínica Santa María:** se conservan la conformidad de antecedentes PAS 140
  y 142 referida en el ICE, su recomendación final de rechazar la DIA y el
  estado Desistido de la ficha. El anexo PAS 156 acredita presentación; siguen
  pendientes su aplicabilidad final y pronunciamientos posteriores.
- **TVN y modificación PRMS:** se registran declaraciones expresas de sus RCA
  históricas sobre no requerir los PAS indicados. No se infiere esto de la
  ausencia de menciones y no se extiende a permisos municipales u obras nuevas.

Son seis lecturas de permisos y dos declaraciones generales de alcance PAS en
cuatro proyectos. Las citas conservan URL, hash del original, página, bloque,
offsets y texto. Se contrastaron visualmente nueve páginas decisivas de cuatro
PDF; cada cita señala si tuvo ese contraste. No se certifica el resto del corpus.
Las fechas de los actos se separan de las fechas de ficha o digitalización:
una digitalización de 2015 no convierte una resolución de 2000 en un acto de 2015.

## Requisitos y proyectos comparables

Los 784 registros son unidades de lectura, **no 784 obligaciones validadas**.
Conservan recomendaciones, condiciones, notas y contexto del literal padre.
Los indicadores lingüísticos son ayudas de revisión. Los cuatro ejemplos con
lectura documental distinguen requisito ambiental, alcance y contenido técnico
con recomendaciones; siguen pendientes de revisión técnica humana.

Solo se agrupan alias del mismo decreto y año, como DS 40/12 y DS 40/2012.
DS 30/1997, DS 95/2001 y DS 40/2012 permanecen separados. El reglamento
desconocido y la compatibilidad de una guía con la fecha del expediente siguen
explícitos. No se deduce que una guía posterior fuera usada en el caso histórico.

Los proyectos normalizados mantienen las fuentes. Se incorporaron capacidad y
niveles declarados en la RCA de Neurocirugía, con cita. Los valores que no se
verificaron siguen nulos. El punto del mapa no se presenta como huella de obra
o área de influencia. PRMS se distingue como instrumento de planificación.
No hay una plaza identificada como tal en el piloto; no se deducen permisos
para plazas nuevas a partir de estos casos por su cercanía.

## Fuentes complementarias

Se consultaron y capturaron por HTTPS estas fuentes oficiales:

- [BNUP para vecinos de Providencia](https://transparencia.providencia.cl/Carpeta/VerTablaV/277792): se conserva el alcance dirigido a vecinos y las condiciones de cada antecedente.
- [Permiso de edificación de Providencia](https://www.providencia.cl/provi/municipalidad/servicios/obras-municipales/permiso-de-edificacion): orientación por materia y acceso a formularios, sin crear una lista universal.
- [Certificados PAS del SEA](https://www.sea.gob.cl/pas-sin-tramite): distinción del alcance ambiental de los certificados.

El catálogo conserva URL, hash HTML, consulta y cita breve; las copias de
auditoría están en `.validation/curacion/fuentes/`. No se asignan estos trámites
a los proyectos del piloto ni se acredita vigencia normativa. Las fichas no
reemplazan normas consolidadas o formularios completos.

## Reproducción sin frontend ni API

Desde esta carpeta, con Python 3.11 o posterior:

```powershell
python Preparador/curacion_datos.py preparar --paquete output/ingesta/2026-10-20-final --salida output/curacion/nueva-version --fuentes output/operaciones/fuentes-complementarias-2026-10-20.jsonl
python Preparador/curacion_datos.py verificar --paquete output/ingesta/2026-10-20-final --salida output/curacion/nueva-version
```

`Preparador/revision_documental_piloto.json` contiene decisiones y referencias.
Se rechaza un paquete original distinto; revisar las citas antes de actualizar.
La salida debe ser nueva o vacía. Para nuevas capturas públicas:

```powershell
python Preparador/fuentes_complementarias.py --salida output/operaciones/nuevas-fuentes.jsonl --capturas .validation/curacion/nuevas-fuentes
```

Se usa validación HTTPS. Si el portal requiere la cadena de confianza del
cliente Windows, obtener los HTML con `Invoke-WebRequest` y usar
`--entrada-html CARPETA`, nombrados por los tres identificadores del catálogo.
En este cierre se usó ese cliente. No se desactiva la validación TLS.

## Comprobaciones y pendientes

Las **17 pruebas Python pasaron en Docker**, incluido OCR real. Las nuevas
comprueban citas de otro proyecto, relaciones no verificadas, rechazo de
otorgamientos inferidos de RCA/ICE, negaciones expresas, regímenes separados,
contexto y offsets UTF-16 entre páginas. El verificador contrastó hashes,
referencias y reconstrucción íntegra de capítulos sin conectarse a la API.
Los 20 casos son un conjunto de desarrollo pendiente de revisión humana,
no una evaluación ciega ni una medida de exactitud de una LLM.

Todos los registros mantienen `validado_para_llm=false`. Falta validación
técnica humana, actos sectoriales cuando correspondan, normativa temporal,
ampliar características y cobertura municipal/sectorial, y resolver archivos
pendientes. Los 27 documentos aplazados, 38 errores y 42 formatos pendientes
del paquete anterior siguen registrados. Esta etapa priorizó revisar evidencia.
Ninguno de los siete expedientes se declara exhaustivo.

La navegación principal del frontend queda a la izquierda a cualquier ancho.
Hasta 770 px usa una columna de iconos con nombres accesibles y sección activa.
Se compiló y desplegó en Docker; se verificaron por HTTP el CSS y la salud de la
API. No se repitió inspección visual del navegador, cuyo acceso había sido
rechazado previamente.

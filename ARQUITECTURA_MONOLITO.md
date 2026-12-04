# Arquitectura del backend

## Organización general

El backend es una aplicación monolítica Spring Boot. La API, las reglas de negocio,
los procesos de ingesta y la persistencia se despliegan juntos. El OCR se ejecuta
como una herramienta Python local dentro del mismo contenedor, sin otra API.

```text
com.mundusTest.pptest/
  controller/          Adaptadores HTTP y respuestas de descarga.
    datos/             Expedientes, tareas, preparación documental y RCA.
    guias/             Catálogo, PDF y preparación de guías.
  service/             Casos de uso y reglas de negocio.
    datos/             Ingesta, corpus, matrices, RCA y tareas.
    guias/             Sincronización y procesamiento del catálogo.
    integracion/       Ejecución local del lector PDF/OCR.
  repository/          Consultas y escrituras SQL con Spring JDBC.
    datos/             Proyectos, documentos, evidencias, tareas y extracciones.
    guias/             Catálogo, versiones PDF, páginas y fragmentos.
  entity/              Modelos de dominio que realmente se utilizan.
  dto/                 Solicitudes y datos transferidos entre capas.
  config/              Clientes externos, ejecutores y tareas programadas.
  support/datos/       Parsers, integridad, cobertura, clasificación y PDF de lectura.
```

El flujo de entrada es `Controller -> Service -> Repository -> PostgreSQL`.
Los servicios pueden usar parsers o clientes externos cuando el caso de uso lo
requiere. Los controladores no acceden directamente a JDBC ni a repositorios.
Las consultas SQL están confinadas a `repository`, sin exponer un `jdbc()` público.

### Expedientes y RCA

- `DatosController` delega en `DatosService`; el servicio coordina ingesta,
  preparación, tareas, matrices y exportaciones. Las descargas se transportan
  como `ArchivoDescargaDTO`; el controlador construye sus cabeceras HTTP.
- `RcaController` utiliza `RcaService` para validar y procesar las EIA seleccionadas.
- `PilotoRequest` y `RcaSeleccionRequest` separan los contratos de entrada de las
  clases de negocio. `DocumentoDescargadoDTO` transporta los bytes y metadatos
  recibidos de una fuente oficial.
- `DatosRepositorio` ofrece operaciones con nombres de dominio para consultar,
  versionar y guardar los resultados. El servicio no construye SQL.
- Los esquemas JSON documentales se conservan porque incluyen metadatos oficiales
  variables. No se introdujo JPA ni una entidad ficticia por cada estructura JSON.

### OCR dentro del monolito

`PreparadorLocalService` ejecuta `Preparador/extractor.py` con argumentos separados
mediante `ProcessBuilder`. Python procesa el texto con pdfplumber y usa Tesseract
para las páginas escaneadas. No hay comunicación HTTP ni un servicio Preparador
separado en Compose.

El proceso tiene límites de tamaño, concurrencia y tiempo, conserva UTF-8 y limpia
los archivos temporales al terminar. Java valida los resultados y los almacena
con sus referencias al documento original. El algoritmo de extracción y los
estados de revisión se mantienen.

Fuera de Docker, configura `PREPARADOR_PYTHON` y `PREPARADOR_SCRIPT`, instala
`Preparador/requirements.txt` y Tesseract con español e inglés. En Docker, estas
dependencias están incluidas. El despliegue contiene tres servicios: frontend,
backend y PostgreSQL.

### Verificación de límites de capas

`ArquitecturaCapasTests` comprueba que JDBC y SQL no vuelvan a aparecer en capas
superiores, que los controladores no importen repositorios y que éstos no dependan
de servicios. Las pruebas funcionales verifican los contratos y la persistencia.

La recomendación de búsqueda vectorial futura está en
[BASE_VECTORIAL.md](BASE_VECTORIAL.md). No se habilitaron extensiones ni embeddings.

## Catálogo y guías oficiales del SEA

Las operaciones de guías pertenecen a la misma aplicación Spring Boot. Las capas
se organizan por responsabilidad y mantienen los contratos HTTP existentes.

```text
controller/guias       Recibir solicitudes y construir respuestas HTTP.
        |
service/guias          Coordinar sincronización, lectura, preparación y exportación.
        |
repository/guias       Ejecutar consultas y escrituras JDBC sobre PostgreSQL.

entity                 SeaDocumento: registro de dominio del catálogo oficial.
dto/guias              Datos compartidos entre extracción, servicios y persistencia.
config                 Configuración de ejecutores y actualización programada.
```

### Responsabilidades

| Operación | Controlador | Servicios principales | Persistencia |
|---|---|---|---|
| Importar y consultar catálogo Excel | `SeaGuiasController` | `SeaSincronizacionService`, `SeaGuiasService`, `SeaCatalogoDescarga`, `SeaCatalogoExcel` | `SeaRepositorio` |
| Descargar y consultar PDF originales | `SeaPdfController` | `SeaPdfIngestaService`, `SeaPdfConsultaService`, `SeaPdfDescarga`, `SeaPdfTextoExtractor` | `SeaPdfRepositorio` |
| Ingesta de PDF por lotes | `SeaPdfLoteController` | `SeaPdfLoteService` | `SeaPdfLoteRepositorio` |
| Normalizar y fragmentar texto | `SeaPreparacionController` | `SeaPreparacionService`, `SeaPreparacionLoteService`, `SeaPreparacionConsultaService`, `SeaTextoPreparador` | `SeaPreparacionRepositorio`, `SeaPreparacionLoteRepositorio`, `SeaPreparacionConsulta` |
| Exportar datos con respaldo | `SeaPreparacionController` | `SeaExportacionJsonService` | `SeaExportacionRepositorio` |

Los controladores utilizan servicios. Las consultas SQL y `JdbcTemplate` están
encapsulados en los repositorios, que no dependen de controladores ni servicios.
Las reglas de limpieza, división en fragmentos y comprobación de evidencias se
mantienen en los servicios.

`SeaDocumento` es un registro de dominio usado por el lector del Excel y la
persistencia. El proyecto usa Spring JDBC; esta entidad no requiere anotaciones
JPA ni introducir otro mecanismo de acceso a la base de datos.

`PdfTextoExtraidoDTO` transporta el resultado de lectura del PDF.
`GuiaPreparacionDTO` define páginas y fragmentos preparados para guardar. Los
metadatos oficiales y los resultados documentales variables conservan sus
estructuras JSON, para evitar descartar información que aún se está definiendo.

### Flujo de procesamiento

1. El controlador solicita una sincronización al servicio.
2. El servicio obtiene el índice oficial, lee sus filas e hipervínculos y entrega
   los registros del catálogo al repositorio.
3. Los servicios de ingesta obtienen los PDF a partir de los enlaces del catálogo.
   El repositorio conserva sus originales y versiones.
4. El servicio de preparación normaliza el texto y genera páginas y fragmentos
   con referencias, hashes y alertas.
5. El repositorio guarda conjuntamente páginas, fragmentos y resumen de preparación
   dentro de una transacción. Si la escritura falla, se revierte esa preparación.
6. El servicio de exportación consulta una versión consistente y comprueba hashes,
   cobertura de páginas y offsets antes de construir el JSON de descarga.

### Comportamiento conservado

- Rutas, parámetros y valores por defecto de los 25 endpoints de guías.
- Tablas, identificadores, originales, versiones y algoritmos de extracción.
- Procesamiento secuencial y registro persistente de lotes interrumpidos.
- Protección de los límites de descarga, tipos de documentos y páginas.
- Estado de revisión de los datos: el refactor no convierte una extracción
  automática en información validada para una LLM.

La comparación de rutas y parámetros queda en
`.validation/refactor-monolito-2026-10-22/contratos-guias.json`.

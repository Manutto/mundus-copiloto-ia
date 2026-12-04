# Revisión técnica — 19 de octubre de 2026

Actualización posterior: se recuperaron los datos completos en PostgreSQL 18 y
se revisó el pipeline PDF/JSON. La configuración y los resultados vigentes están
en [README.md](README.md) y [REVISION_PDF_LLM.md](REVISION_PDF_LLM.md). Los recuentos
y detalles de Docker de abajo describen la primera revisión, antes de la recuperación.

La estructura actual es razonable para el catálogo de 93 documentos del ejemplo.
Hay separación entre controladores, servicios y repositorios; las consultas JDBC
usan parámetros y las escrituras importantes se agrupan en transacciones.
La búsqueda de fragmentos ya cuenta con un índice GIN de texto completo en español.
El procesamiento secuencial de PDF evita lanzar decenas de descargas al SEA.

Esto es una revisión de código y funcionamiento local. No se realizaron pruebas
de carga ni mediciones de rendimiento sobre los PDF reales almacenados previamente;
por tanto, no permite afirmar que todo el sistema sea óptimo para cualquier escala.

## Correcciones realizadas

| Área | Problema encontrado | Cambio |
| --- | --- | --- |
| Estructura | Carpetas `pptest7` y `frontend` | Renombradas a `Backend` y `Frontend`; referencias de rutas actualizadas |
| Compilación React | `metadata.document` no existía en el contrato TypeScript ni en la API | Se utiliza `metadata.documento` |
| Build de Vite | Escribía en una ruta hermana que no correspondía al backend | Salida propia `Frontend/dist`; Nginx sirve el bundle |
| Carga inicial | El mapa y las demás vistas se importaban al inicio | Vistas secundarias y CSS de Leaflet cargados al abrirlas |
| Consultas del frontend | Solicitudes sustituidas seguían activas; una búsqueda anterior podía sustituir una nueva | Cancelación al refrescar, cambiar documento, desmontar o repetir una búsqueda |
| Formato | Se creaban formateadores de fecha/número en cada llamada | Instancias `Intl` compartidas |
| Configuración | Contraseña real en código y usuarios distintos entre Java y Compose | Contraseña obligatoria por entorno, usuario coherente y `.env.example`; `.env` local aleatorio |
| Errores API | Los mensajes de `ResponseStatusException` no tenían un formato explícito para el frontend | Problem Details habilitado en Spring MVC |
| Extractor por URL | Aceptaba destinos arbitrarios, sin límites de lectura ni validación de redirecciones | HTTPS y dominios autorizados, validación en cada salto, tamaño máximo y tiempos de conexión/lectura |
| PDF | El extractor histórico no limitaba la cantidad de páginas | Límite compartido `sea.pdf.max-paginas` |
| Dependencias Java | POI 5.2.3 y PDFBox 2.0.30 | POI 5.5.1 y PDFBox 2.0.37, conservando la API de PDFBox 2 |
| Maven | Scripts wrapper sin su archivo de configuración | Restaurado `.mvn/wrapper/maven-wrapper.properties` |
| Docker | Solo existía Compose para PostgreSQL | Compose completo con builds por etapas, volumen persistente, backend sin root, proxy y comprobaciones de salud |

La actualización de POI también cubre el aviso
[CVE-2025-31672 publicado por Apache](https://poi.apache.org/), que afecta la
validación de archivos OOXML en versiones anteriores a 5.4.0. PDFBox 2.0.37 figura
como versión publicada de la rama compatible en la
[página oficial de descargas](https://pdfbox.apache.org/download.html).

El arranque usa dependencias `service_healthy` siguiendo la
[documentación de Compose](https://docs.docker.com/compose/how-tos/startup-order/).

## Validación realizada

- Build de React/TypeScript y de la imagen Java: correctos.
- 19 pruebas Java aprobadas, sin fallos ni pruebas omitidas, con Java 17 y PostgreSQL 17 en Docker.
- La prueba de integración importa el XLSX de 93 registros, almacena una versión de prueba, prepara su texto, verifica idempotencia y consulta páginas, fragmentos, búsqueda, auditoría y versiones. Comprueba que el binario y el texto originales permanecen intactos; revierte sus escrituras al terminar.
- Pruebas de rechazo de URLs internas/disfrazadas y respuesta de salud ante una base no disponible.
- `npm audit`: cero vulnerabilidades reportadas por el registro en esta ejecución. No equivale a una auditoría completa de seguridad.
- Compose validado y servicios arrancados; PostgreSQL, Backend y Frontend pasan sus comprobaciones de salud.
- Comprobación HTTP de `/app/`, `/api/health`, auditoría, catálogo, historiales y herramientas HTML anteriores.

La compilación local generó un módulo inicial de aproximadamente 162,9 kB
(52,6 kB comprimido). El módulo del mapa queda separado, con aproximadamente
161,4 kB (47,6 kB comprimido), y se solicita al abrir esa vista. No se midió una
comparación de tiempos antes/después en navegador.

## Pendientes y límites

1. **Autenticación y autorización antes de publicar.** Los endpoints de sincronización, importación y procesamiento aceptan escrituras sin usuario. Compose publica únicamente el frontend en `127.0.0.1`, apropiado para uso local.
2. **Una sola instancia del backend.** Los bloqueos son `synchronized`/`AtomicBoolean` dentro del proceso. Al arrancar se cierran lotes incompletos. Para varias réplicas se necesita coordinación en PostgreSQL o una cola de trabajos.
3. **Migraciones de esquema.** `schema.sql` con `CREATE IF NOT EXISTS` permite arrancar, pero no gestiona cambios de columnas/versiones. Conviene incorporar Flyway o Liquibase antes de evolucionar el modelo en un entorno compartido.
4. **Carga y memoria con documentos reales.** PDFBox/POI y los binarios/JSONB se cargan en memoria. Hace falta medir heap, duración y tamaño de la base antes de decidir streaming, almacenamiento de objetos o procesos separados de extracción.
5. **Tiempos de descarga en la ingesta SEA.** `SeaPdfDescarga` y `SeaCatalogoDescarga` limitan bytes y configuran timeout HTTP, pero utilizan `BodyHandlers.ofInputStream`; una política de tiempo total e inactividad del cuerpo requiere tratamiento adicional para servidores que interrumpen la transferencia.
6. **Consistencia del extractor histórico.** Conserva su contrato de devolver `status=error` con HTTP 200. Conviene migrarlo a errores HTTP coherentes cuando se puedan actualizar sus consumidores.
7. **Pruebas de interfaz.** Se verificaron compilación, HTTP y flujo de datos, pero no una suite automatizada de interacción del navegador ni la disponibilidad real del ArcGIS/SEA. Las pruebas del servicio geográfico usan respuestas simuladas.

Los datos previos no se migraron al nuevo volumen. La instancia de la aplicación
arranca vacía; el volumen de pruebas es independiente. Las instrucciones actuales
están en [README.md](README.md).

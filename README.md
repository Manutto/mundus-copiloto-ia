# Mundus: Backend + Frontend + PostgreSQL

`Backend/` usa Java 17 y Spring Boot. `Frontend/` usa React, TypeScript y Vite.
Docker Compose compila ambos y arranca PostgreSQL, backend y frontend. El lector
de PDF y OCR con Tesseract se ejecuta localmente dentro del backend monolítico.

La organización Controller -> Service -> Repository, los DTO y la configuración
se explican en [ARQUITECTURA_MONOLITO.md](ARQUITECTURA_MONOLITO.md).
La recomendación de pgvector para una etapa posterior está en
[BASE_VECTORIAL.md](BASE_VECTORIAL.md).

Cómo trabajamos (ramas, PRs, pruebas y reglas del equipo): [docs/CONTRIBUIR.md](docs/CONTRIBUIR.md).

## Equipo

Equipo Bravo, Taller de Agentes Virtuales Inteligentes (TAVI), USACH 2026-2.

- Eduardo Bahamondes
- Daniel Díaz (I1: entrada SDI, contratos y proyecto versionado)
- Bruno Gutierrez
- Manuel Orellana
- Jean Rojas
- Manuel Vasquez

| Integrante | Nombre | Rol |
| --- | --- | --- |
| I1 | Daniel Díaz | Entrada: formulario SDI, contratos y proyecto versionado |
| I2 | | Corpus de DdP de igual tipología |
| I3 | | Base vectorial y RAG |
| I4 | | Servicio LLM y guardrails |
| I5 | | Orquestación, Word, Excel y costos |
| I6 | | Vista del pre-informe, evaluación de modelos y demo |

## Archivos que no están en el repo

El repo es público, así que algunos archivos se guardan fuera de él:

| Qué | Dónde se consigue | Para qué se usa |
| --- | --- | --- |
| SDI real de Mundus, respuestas del cliente e índices de las DdP de ejemplo | Se comparte por el canal privado del equipo | Referencia del formulario y del catálogo. El catálogo y el ejemplo C2 del repo están anonimizados |
| Paquetes de ingesta y curación (`output/ingesta/`, `output/curacion/`, `output/preparacion/`) | Se regeneran con el backend (secciones "Preparación estructurada" y "Operación sin frontend") o se comparten por el canal privado del equipo | Corpus del RAG e indexación en pgvector |
| `.env` | Se crea desde `.env.example` | Credenciales locales |

`output/` está en `.gitignore`: lo que se genere ahí queda solo en tu equipo.

## Arranque con Docker

Abre Docker Desktop con contenedores Linux y una terminal en la raíz del repo.
Si todavía no tienes `.env`, créalo desde la plantilla y define `DB_PASSWORD`:

```powershell
Copy-Item .env.example .env
notepad .env
```

`.env` está excluido de Git y de las imágenes. La contraseña no se incorpora al código.

```powershell
docker compose up --build -d --wait
```

Abre **http://localhost:8080/app/**. La raíz redirige a la app. El visor anterior
sigue en http://localhost:8080/visor.html y el extractor en
http://localhost:8080/index.html.

```powershell
docker compose ps
docker compose logs -f backend
docker compose down
```

`down` conserva la base PostgreSQL 18 en el volumen `mundus_mundus_pgdata18`.
**No uses `down -v` si necesitas conservar los datos.** Para actualizar el código,
repite `docker compose up --build -d --wait`. Si el puerto está ocupado, cambia
`FRONTEND_PORT` en `.env` (por ejemplo, 8081).

Nginx sirve React y reenvía `/api/` al backend dentro de la red de Docker.
Java publica su API directamente en `127.0.0.1:8081` (`API_PORT` en `.env`).
La preparación por comandos usa esa API y no depende del frontend.
La web de demostración y administración escucha en `127.0.0.1:8080`
y PostgreSQL en `127.0.0.1:5433`. Compose espera a que PostgreSQL responda y a que `/api/health`
confirme la conexión a la base antes de iniciar el frontend.

## Datos y tareas automáticas

Se recuperó una copia de `mundus` desde PostgreSQL 18 del equipo: 93 PDF, 6.348
páginas y 11.229 fragmentos. La base original en el puerto 5432 se conserva.
La copia de Docker está en un volumen nuevo de PostgreSQL 18; también se conserva
el volumen anterior de Docker 17, que solo contenía los 93 títulos del catálogo.
Los respaldos están en `.validation/backups/` y están excluidos de Git.

Para inspeccionar la copia con pgAdmin u otro cliente:

| Campo | Valor |
| --- | --- |
| Host | `localhost` |
| Puerto | `5433` (variable `DB_PORT`) |
| Base | `mundus` |
| Usuario | `postgres` |
| Contraseña | El valor de `DB_PASSWORD` en `.env` |

La copia y la base original son independientes: sus cambios posteriores no se
sincronizan automáticamente. Cambiar la clave de `.env` no cambia la contraseña
de un usuario que ya existe dentro de un volumen de PostgreSQL.

Para cargar desde el catálogo oficial, abre **Sincronizaciones** y ejecuta, en orden:

1. **Revisar Excel ahora**.
2. **PDF pendientes**. Consulta el avance; al terminar inicia la preparación.
3. Si quedaron versiones pendientes, **Preparar versiones pendientes**.

Estas acciones descargan información del SEA y pueden tardar; no son necesarias
para volver a cargar los PDF que ya se recuperaron. No se ejecutaron descargas
masivas durante la validación. La prueba de importación usa el XLSX de
ejemplo en una base de pruebas separada.

`SEA_GUIAS_PROGRAMACION_HABILITADA=true` conserva las tareas automáticas existentes
(04:00 diario, PDF domingos a las 05:00 y preparación diaria a las 06:30, Santiago).
Puedes desactivarlas en `.env`. Solo se ejecutan mientras el backend esté encendido.

Los endpoints administrativos todavía no tienen autenticación. Esta configuración
está preparada para uso local; publicar el sistema requiere control de acceso.

El extractor por URL acepta HTTPS de `sea.gob.cl` y `www.sea.gob.cl`. Para otro
servidor confiable, agrega su hostname exacto en `EXTRACTOR_ALLOWED_HOSTS` dentro
de `.env` (lista separada por comas) y recrea el backend. No se admiten comodines.
Las cargas de PDF/PPT desde el computador siguen disponibles.

## Desarrollo con Java y React en el equipo

Usa Java 17 y Node 22. Puedes usar directamente el PostgreSQL original del equipo
en el puerto 5432 o la copia de Docker en el puerto 5433. Comprueba `JAVA_HOME`: en el equipo revisado apuntaba a
Java 11 aunque `java -version` mostraba Java 26. Docker usa su propio Java 17.

Para arrancar solo PostgreSQL de desarrollo, desde `Backend/`:

```powershell
docker compose --env-file ../.env up -d --wait
```

Este Compose opcional usa su propio volumen (`mundus-local_mundus_pgdata18`) y publica
PostgreSQL en `127.0.0.1:5434`. Es independiente del Compose completo y comienza
vacío. No necesitas ejecutarlo si usas la instalación existente.

Configura `DB_USER` y `DB_PASSWORD` en la terminal donde ejecutes Java con los
valores de `.env`. Si cambiaste el nombre de la base, configura también `DB_URL`:

```powershell
$env:DB_URL = 'jdbc:postgresql://localhost:5432/mundus'
$env:DB_USER = 'postgres'
# Configura DB_PASSWORD con tu valor local, sin incorporarlo al código.
.\mvnw.cmd spring-boot:run
```

Para usar la preparación estructurada mientras ejecutas Java fuera de Docker,
instala `Preparador/requirements.txt` y Tesseract con español e inglés. Configura
`PREPARADOR_PYTHON` con el ejecutable Python y `PREPARADOR_SCRIPT` con la ruta de
`Preparador/extractor.py`. Java ejecuta ese lector como proceso local. La imagen
Docker del backend ya incluye estas dependencias y configuración.

En otra terminal, desde `Frontend/`:

```powershell
npm.cmd ci
npm.cmd run dev
```

Abre http://localhost:5173/app/. Vite reenvía `/api` a Java en el puerto 8080.
`npm.cmd run build` genera `Frontend/dist`; Docker lo copia a Nginx. Para servir
el bundle con Java manualmente, copia el contenido de `dist` a
`Backend/src/main/resources/static/app` y vuelve a empaquetar el backend.

El wrapper Maven incluye `.mvn/wrapper/maven-wrapper.properties`. El primer uso
requiere Internet para descargar Maven y sus dependencias.

## Pruebas reproducibles

Desde esta carpeta:

```powershell
docker compose -p mundus-tests -f compose.yaml -f compose.test.yaml run --rm tests
docker compose -p mundus-tests -f compose.yaml -f compose.test.yaml down
```

Las pruebas usan Java 17 y PostgreSQL reales en una red y un volumen separados de
la aplicación. La prueba del flujo documental revierte sus cambios al terminar.
La caché Maven de pruebas se conserva para ejecuciones posteriores.

Desde `Frontend/`:

```powershell
npm.cmd run typecheck
npm.cmd run build
npm.cmd audit
```

## Exportación para revisar el contexto de una LLM

En **Biblioteca SEA**, abre un documento y usa **Exportar JSON**. También puedes
consultar `GET /api/guias/preparacion/documentos/GUIA/26/exportar-json`.
Incluye el PDF identificado por SHA-256 y URL, metadatos, texto original y limpio,
alertas y fragmentos con offsets UTF-16 y páginas del PDF.

La exportación comprueba hashes y offsets. Su campo `validado_para_llm=false`
advierte que las columnas, tablas, fórmulas e imágenes aún requieren revisión.
`LISTO` en la preparación significa que no se activaron las alertas textuales
heurísticas; no certifica que la página sea fiel al diseño original.

Consulta `REVISION_PDF_LLM.md` para los resultados de la auditoría del corpus y
`REVISION_TECNICA.md` para la revisión general del proyecto.

## Preparación estructurada y expedientes por zona

En **Preparación de datos** están el piloto de seis proyectos cerca de Clínica
Santa María, sus documentos, evidencias literales de PAS, tareas y exportaciones.
Puedes continuar descargas por fuente y preparar rangos adicionales de PDF.
En **Explorador de proyectos**, busca por región, año de presentación o nombre,
independientemente o combinados. La búsqueda comienza sin región ni área impuestas.
Solo devuelve proyectos con estado oficial **Aprobado** o **En Calificación**
(en trámite), tanto DIA como EIA. Este filtro se aplica en el SEA antes del límite
de resultados, también en `/api/proyectos/area`.
El nombre admite palabras parciales, sin distinguir mayúsculas ni tildes.
Puedes combinar estos filtros con DIA/EIA. Las herramientas del mapa están en
**Filtrar por área (opcional)**, cerrado por defecto; al cerrarlo se desactiva
el recorte geográfico. También puedes enviar el formulario con Enter.
La región corresponde al campo declarado por el SEA; los proyectos interregionales
tienen una opción propia. Los filtros se aplican en origen antes del límite por tipo.
Selecciona un proyecto y usa **Preparar este proyecto**. Sin recorte de mapa, la
preparación utiliza un entorno pequeño del punto del proyecto.

API del buscador:

- `GET /api/proyectos/filtros`: regiones y rango de años disponibles en el selector.
- `GET /api/proyectos/buscar?region=RM&anio=2020&tipo=TODOS&limite=50`:
  región y año opcionales; el año filtra `FECHA_PRESENTACION`, desde el inicio
  del año inclusive hasta el inicio del siguiente exclusivo. Se pueden agregar
  `minLon`, `minLat`, `maxLon`, `maxLat` para combinar con un rectángulo.
- `GET /api/proyectos/buscar?nombre=clinica%20santa%20maria&tipo=TODOS&limite=50`:
  busca palabras del nombre sin exigir región, año o coordenadas. `nombre` tiene
  hasta 150 caracteres y se puede combinar con los demás filtros. Los símbolos
  `%` y `_` escritos por el usuario son literales, no comodines.
- `GET /api/proyectos/area`: conserva el contrato anterior por coordenadas.

Una región sin seleccionar consulta todas; un año sin seleccionar no restringe
fechas e incluye proyectos sin fecha informada. El catálogo permite 1990 hasta
el año actual. No se filtra por fecha de calificación ni se altera el corpus
preparado anteriormente.

Para resolver nombres con y sin tildes, el SEA preselecciona candidatos y el
backend contrasta sus nombres normalizados antes de contar resultados. Pagina
cuando hace falta, hasta 1.000 candidatos por tipo. Si alcanza ese límite sin
completar la búsqueda, la respuesta indica `limite_revision_nombre=true` y la
interfaz pide precisar los filtros. Los nombres originales no se modifican.

No se conectaron modelos ni se generaron embeddings. Los JSON conservan
`validado_para_llm=false`; la validación de significado, permisos y fidelidad visual
continúa siendo humana. Los originales y la preparación anterior se conservan.

Consulta `PREPARACION_DATOS.md` para el alcance, contrato, límites y reproducción
de las verificaciones. Los resultados locales están en `output/preparacion/`.

La misma vista incluye **Preparar / actualizar matrices de permisos** y, al
seleccionar un proyecto, la relación **proyecto → PAS → guía y capítulos de
requisitos**. Las matrices conservan los estados como pendientes de determinar,
las citas de proyecto y los apartados literales de las guías. Una alerta indica
si hay fuentes nuevas desde la preparación de la matriz. Ver
`MATRIZ_PERMISOS.md` y los JSON en `output/matrices/`.

## Operación sin frontend

El front se conserva para la reunión inicial y para administración básica. La
preparación de datos y sus exportaciones funcionan directamente contra el backend.
Ver `OPERACION_DATOS.md` para los comandos, el contrato JSONL y el estado actual.
El paquete de este cierre está en `output/ingesta/2026-10-20-final/`.

La capa posterior de revisión está en `output/curacion/2026-10-20-final/`.
Incluye lecturas documentales con citas, requisitos literales y casos de evaluación.
Ver `CURACION_DATOS.md` para reproducirla y conocer sus límites de validación.

## RCA de las EIA seleccionadas

[Uso, OCR, cobertura, trazabilidad y límites de la extracción de RCA](RCA_EIA.md).

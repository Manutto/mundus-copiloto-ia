# Cómo contribuir · Copiloto IA Mundus (equipo Bravo, TAVI USACH 2026-2)

Las reglas técnicas obligatorias están en [`docs/DAS.md`](DAS.md). Este archivo resume cómo trabajamos día a día. Respuestas, código, comentarios y commits van en español.

## Qué estamos construyendo
Módulo I del Copiloto IA para la consultora ambiental Mundus. El consultor ingresa un proyecto con los datos de la **SDI** (Solicitud de Información) y el sistema genera:
1. Un **Word editable** con el borrador del **Capítulo 1 "Descripción de Proyecto" (DdP)**, con la estructura de los arts. 18 (EIA) y 19 (DIA) del D.S. 40.
2. Un **Excel de faltantes** con el formato de la SDI: qué falta, qué decisión depende de ese dato, el responsable y el plazo.

Fuentes del RAG: las guías del SEA y las DdP de proyectos de igual tipología, aprobados o en calificación, ingresados en los últimos 2 años. No se usan RCA. Los requisitos del cliente mandan sobre todo lo demás; se comparten por el canal privado del equipo (el repo es público).

## Documentos de referencia
- Plan por integrante: `docs/plan/PLAN_TRABAJO.md` (léelo antes de planificar una tarea nueva).
- Decisiones: `docs/DECISIONES.md`. Estado y pendientes: `docs/ESTADO.md`. Bitácora: `docs/bitacora.md`.
- Contratos JSON entre módulos (C1–C4) y validador: `docs/contratos/`.
- Arquitectura previa: `ARQUITECTURA_MONOLITO.md`, `BASE_VECTORIAL.md` y `README.md`.

## Arquitectura (resumen)
- `Frontend/`: React 18, TypeScript 5 y Vite 6, servido por Nginx. Las rutas van en `src/services/routes.ts` y las vistas nuevas se cargan con `lazy()` en `App.tsx`.
- `Backend/`: Java 17, Spring Boot 4 y Spring JDBC (sin JPA). Paquete `com.mundusTest.pptest`. Patrón **Controller → Service → Repository**: el controlador nunca importa repositorios y el SQL vive solo en `repository/`. Lo verifica `ArquitecturaCapasTests`. El esquema está en `src/main/resources/schema.sql`, con `CREATE ... IF NOT EXISTS`.
- `Asistente/` (Python con FastAPI): `/rag/*` (Integrante 3) y `/llm/*` (Integrante 4). Solo se expone en la red interna de Docker.
- PostgreSQL 18 con pgvector. Embeddings `intfloat/multilingual-e5-base` de 768 dimensiones, con los prefijos `query: ` y `passage: `.

## Equipo y dueños de módulo
| Integrante | Módulo |
| --- | --- |
| I1 | Entrada: contratos C1–C4, catálogo SDI, formulario, proyecto versionado, sanitizador de entrada; pipeline y DAS |
| I2 | Corpus de DdP de igual tipología |
| I3 | Base vectorial y RAG (pgvector, `/rag/buscar`) |
| I4 | Servicio LLM (salida estructurada, respaldo con Ollama, guardrails) |
| I5 | Orquestación `/api/mundus/proyectos/{id}/preinformes`, Word y Excel con Apache POI, costos |
| I6 | Vista del pre-informe, evaluación de modelos y demo |

**No modifiques el módulo de otro integrante sin avisarle.** Si una tarea lo necesita, deja la propuesta en `docs/ESTADO.md` (sección "Bloqueos / pendiente con otros").

## Reglas de trabajo
- Todo entra a `main` por PR, con 1 aprobación y los checks del pipeline en verde (DAS, secciones 6 y 9). Nadie hace commit directo a `main`.
- Ramas `feature/B0x-descripcion`, `fix/…`, `chore/…` y `docs/…`. Commits pequeños que empiezan con el ID del backlog, por ejemplo `B03: agrega versionado del proyecto`. Sin líneas de atribución a herramientas de IA.
- Antes de programar, lee el contrato involucrado en `docs/contratos/`. Los cambios a un contrato (C1–C4) se registran en `docs/DECISIONES.md` y se actualiza su ejemplo JSON.
- Sin secretos en el código: solo `.env.example` con los valores vacíos. `.env` no se sube.
- Toda entrada de usuario pasa por `SanitizadorEntrada` antes de guardarse o de enviarse a un LLM.
- Pruebas obligatorias para la lógica nueva (JUnit en `Backend/src/test`, pytest en `Asistente/tests`).
- No se suben datos del cliente ni archivos de asistentes de IA (`CLAUDE.md`, `.claude/`, `AGENTS.md`, prompts personales, notas personales; lista completa en el DAS, sección 8). Cada uno guarda su copia local.

## Al terminar una tarea
1. **`docs/ESTADO.md`**: marca lo hecho, lo que sigue y los bloqueos, con la fecha. Actualiza la tabla del backlog si cambió un estado.
2. **`docs/DECISIONES.md`**: una línea por decisión nueva o cambiada (fecha, decisión, motivo). Nunca se borran decisiones antiguas; se marcan como reemplazadas.
3. **`docs/bitacora.md`**: una fila con fecha, integrante, tarea, horas aproximadas, herramienta de IA usada y para qué (alimenta la tabla de distribución de tareas del informe).

Mantén estos archivos breves y factuales. Si `docs/ESTADO.md` supera unas 150 líneas, resume lo antiguo en la sección "Historial".

## Primer arranque y datos

Pasos para dejar el sistema funcionando en un equipo nuevo, con PowerShell desde la raíz del repo. Los tiempos del paso 3 se midieron el 2026-12-05 con Docker Desktop en un notebook y dependen de la conexión con `sea.gob.cl`. Los marcados "por confirmar" todavía no se han medido: quien los mida los anota aquí.

### 1. Crear el `.env`

```powershell
Copy-Item .env.example .env
notepad .env
```

- Define `DB_PASSWORD` con una clave local tuya. Es la única variable obligatoria; las demás tienen valor por defecto.
- Si el puerto 5433 está ocupado, cambia `DB_PORT`. Si el 8080 está ocupado, cambia `FRONTEND_PORT`.
- `.env` no se sube al repo ni se comparte por chat.

### 2. Levantar con Docker

Abre Docker Desktop (contenedores Linux) y ejecuta:

```powershell
docker compose up --build -d --wait
```

- La primera vez se construyen las imágenes y se descargan Maven, npm y las imágenes base, así que necesita Internet.
- Abre http://localhost:8080/app/. La API queda en http://localhost:8081.
- `docker compose down` apaga el sistema y conserva la base. `down -v` **borra la base local**: úsalo solo si quieres partir de cero o si el backend falla con "password authentication failed".
- La base parte vacía, pero con el esquema creado (`schema.sql`), incluida la tabla `rag_fragmento` del RAG.

### 3. Poblar la base desde Sincronizaciones

En la app, abre **Sincronizaciones** → **Acciones manuales** y ejecuta en este orden. Cada botón pide confirmación y descarga información de `sea.gob.cl`.

| Paso | Botón | Qué hace | Tiempo |
| --- | --- | --- | --- |
| 1 | **Revisar Excel ahora** | Descarga el Excel del catálogo de guías del SEA y registra las guías y criterios. El resultado aparece en "Historial del índice Excel". | 8,6 s (91 registros) |
| 2 | **PDF pendientes** | Inicia un lote que descarga los PDF del catálogo que todavía no están en la base. Avanza en segundo plano: revisa el historial de lotes con **Actualizar**. Al terminar, inicia la preparación. | 5 min 38 s (91 PDF) |
| 3 | **Preparar versiones pendientes** | Limpia y fragmenta las versiones de PDF que quedaron sin preparar. Úsalo solo si el paso 2 dejó versiones pendientes. | 26 s (91 versiones, la que inicia el paso 2) |

- Las tareas programadas (Excel diario a las 04:00, PDF los domingos a las 05:00 y preparación diaria a las 06:30, hora de Santiago) solo corren con el backend encendido. Se desactivan con `SEA_GUIAS_PROGRAMACION_HABILITADA=false` en `.env`.
- Lo que se prepara aquí se ve en **Biblioteca SEA**.
- Estos tres pasos usan solo Java (PDFBox). El OCR con tesseract (Preparador) corre aparte, en **Preparación de datos**, cuando se prepara una guía con OCR: 12 páginas tomaron 26 s (medido con la GUIA 53, páginas 1 a 12, dos de ellas por OCR).

### 4. Cargar el corpus del RAG

El paquete de fragmentos (`fragmentos.jsonl`, unos 11.229 fragmentos de 93 PDF) no está en el repo: se comparte por el canal privado del equipo.

1. Cópialo en `output/ingesta/2026-10-20-final/fragmentos.jsonl`, en la raíz del repo. `output/` está en `.gitignore`.
2. Indexa los fragmentos en `rag_fragmento` con el script de I3, desde `Asistente/`:

```powershell
cd Asistente
py -3.11 -m venv .venv
.\.venv\Scripts\Activate.ps1
pip install -r requirements.txt
$env:DB_PORT = '5433'   # el puerto de DB_PORT en tu .env
# Configura DB_PASS en esta terminal con el mismo valor de DB_PASSWORD (ver la nota).
python rag\indexar.py --archivo ..\output\ingesta\2026-10-20-final\fragmentos.jsonl
```

- La primera ejecución descarga el modelo `intfloat/multilingual-e5-base`, así que necesita Internet. Tiempo de indexación: por confirmar.
- Para probar con pocos fragmentos, agrega `--limite 200`.
- Para comprobar la búsqueda: `python rag\buscar.py "vida útil del proyecto" --top-k 5`.
- **Nota:** mientras I3 corrige el bug, `indexar.py` lee `DB_PASS` y no `DB_PASSWORD` (pendiente en `docs/ESTADO.md`). Si no defines `DB_PASS`, usa `postgres` y falla la autenticación. No escribas la clave en ningún archivo del repo.

## Hooks locales (lefthook)

Los hooks revisan cada commit y cada push antes de que lleguen a GitHub (DAS, sección 10). No modifican archivos: si algo falla, detienen la operación y dicen qué corregir.

| Hook | Qué revisa |
| --- | --- |
| pre-commit | Prettier (`--check`) en los archivos de `Frontend/` que están en el stage; Gitleaks sobre el stage; archivos de asistentes de IA (`scripts/check-archivos-ia.sh --staged`); `validar_plantillas.py` si el stage toca plantillas, casos, presupuestos, el mini-corpus o los contratos |
| pre-push | Pruebas de `scripts/` (pytest) y Vitest del frontend |

Instalación en Windows, una vez por equipo, con PowerShell desde la raíz del repo:

```powershell
npm install -g lefthook@2.2.2
winget install --id Gitleaks.Gitleaks --version 8.30.1 -e
cd Frontend; npm ci; cd ..
py -3.11 -m venv .venv
.\.venv\Scripts\Activate.ps1
python -m pip install --only-binary ':all:' --require-hashes -r scripts\requirements.txt
lefthook install
```

- Los hooks usan el `python` que esté activo: activa `.venv` en la terminal desde la que haces commit (o en la de VS Code).
- `check-archivos-ia.sh` corre con el `sh` de Git for Windows; no hay que instalar nada más.
- Si `winget` no tiene la versión 8.30.1, descarga `gitleaks_8.30.1_windows_x64.zip` del release oficial y deja `gitleaks.exe` en una carpeta del `PATH`.
- `lefthook install` solo escribe en `.git/hooks`. Para quitarlos: `lefthook uninstall`.
- Saltarse un hook con `--no-verify` no evita nada: el job `seguridad` del CI corre las mismas revisiones sobre todo el repo.

## Comandos (Windows PowerShell)
- Todo el sistema: `docker compose up --build -d --wait` (app en http://localhost:8080/app/, API en :8081).
- Pruebas del backend: `docker compose -p mundus-tests -f compose.yaml -f compose.test.yaml run --rm tests` (no publica puertos), o `.\mvnw.cmd test` dentro de `Backend/`.
- Contratos: `python docs/contratos/validar_ejemplos.py`.
- Revisar una imagen como el job `imagen` (después de `docker compose build`; usa el socket de Docker para leer la imagen local):
  - `docker run --rm -v //var/run/docker.sock:/var/run/docker.sock aquasec/trivy:0.76.1 image --timeout 20m --severity HIGH,CRITICAL --ignore-unfixed --exit-code 1 mundus-backend`
  - `docker run --rm -v //var/run/docker.sock:/var/run/docker.sock goodwithtech/dockle:v0.4.15 --exit-code 1 mundus-backend`
  - Lo mismo con `mundus-frontend`. Escanear un `docker save` montado desde Windows es muy lento y Trivy corta por tiempo.
- Frontend: `npm.cmd ci`, `npm.cmd run typecheck`, `npm.cmd run build` y `npm.cmd run dev` dentro de `Frontend/`.
- Si 5433 está ocupado, cambia `DB_PORT` en `.env`.
- Si el backend falla con "password authentication failed", el volumen de PostgreSQL se creó con otra clave: `docker compose down -v` (**borra la base local**) y volver a levantar.
- En Windows PowerShell 5, el cuerpo de un error 4xx se lee con `$_.Exception.Response.GetResponseStream()` y no con `$_.ErrorDetails`.
- Trabaja con el repo **fuera de OneDrive** (o pausa OneDrive mientras compilas).

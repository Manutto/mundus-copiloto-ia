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

## Comandos (Windows PowerShell)
- Todo el sistema: `docker compose up --build -d --wait` (app en http://localhost:8080/app/, API en :8081).
- Pruebas del backend: `docker compose -p mundus-tests -f compose.yaml -f compose.test.yaml run --rm tests` (no publica puertos), o `.\mvnw.cmd test` dentro de `Backend/`.
- Contratos: `python docs/contratos/validar_ejemplos.py`.
- Frontend: `npm.cmd ci`, `npm.cmd run typecheck`, `npm.cmd run build` y `npm.cmd run dev` dentro de `Frontend/`.
- Si 5433 está ocupado, cambia `DB_PORT` en `.env`.
- Si el backend falla con "password authentication failed", el volumen de PostgreSQL se creó con otra clave: `docker compose down -v` (**borra la base local**) y volver a levantar.
- En Windows PowerShell 5, el cuerpo de un error 4xx se lee con `$_.Exception.Response.GetResponseStream()` y no con `$_.ErrorDetails`.
- Trabaja con el repo **fuera de OneDrive** (o pausa OneDrive mientras compilas).

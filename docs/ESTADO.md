# Estado del proyecto

Última actualización: 2026-12-09 · Sprint hacia E3 (2026-12-18). Las reglas técnicas están en `docs/DAS.md` y la forma de trabajo en `docs/CONTRIBUIR.md`.

## Ahora (Integrante 1)
- [x] Día 1: contratos C1–C4 publicados en `docs/contratos/` con ejemplos validados (2026-11-28).
- [x] Días 2–3: backend del proyecto versionado (B03) y `SanitizadorEntrada` (B04), 2026-11-28.
- [x] Días 3–5: formulario SDI en React (B03), 2026-11-29. Evidencia: 7 capturas en el navegador para el informe.
- [ ] Siguiente: avisar a I6 que puede reutilizar `services/mundus.ts` (ErrorMundus conserva `errores`) y `types/mundus.ts`.
- [x] `.gitattributes` con `eol=lf` en la raíz (2026-12-04): `npm run format:check` ya no falla en Windows por CRLF.
- [x] DAS 1.1 en `docs/DAS.md` (2026-12-04, PR `docs/das`): tabla de versiones real, pendientes de versiones (DAS 3.1), nota de Python (DAS 3.2), AgentOps y FinOps. Decisiones D24 y D25. Falta la aprobación del equipo.
- [x] Pipeline de CI en `main` (PRs #1 a #9, 2026-12-06): jobs `calidad`, `seguridad`, `evaluacion` e `imagen` en verde en `main` `f991501`.
- [x] Ruleset `proteger-main` activo (Manutto, 2026-12-06): PR con 1 aprobación de otro integrante, solo merge commit, sin borrado ni force push, checks obligatorios `calidad`, `seguridad`, `evaluacion` e `imagen`, sin "up to date". Secret `SONAR_TOKEN` y etiquetas `eval-llm` y `costo-aprobado` creados.
- [x] 2026-12-07 (I1): PR #10 `chore/ci-sonar` (D28) en `main` `fb80b57`: job `sonar` después de `calidad` con la cobertura de JaCoCo, Vitest y `scripts/` (`pytest-cov` 7.1.0), `sonar-project.properties`, `sonarqube-scan-action` v8.5.0 por SHA y Quality Gate con espera. No es check obligatorio hasta después de E3. En el PR, SonarCloud marcó `pythonsecurity:S8707` (path traversal por argumentos de línea de comandos) en `scripts/revisar_quality_gate.py`: se corrigió sin marcar falsos positivos, quitando la opción `--reporte` (el reporte se lee siempre de `.scannerwork/report-task.txt`) y consultando solo `https://sonarcloud.io` (si el reporte trae otro `serverUrl`, el script falla sin pedir nada). Quality Gate del PR en verde. CI de `main` `fb80b57` (run 47746741206): los 5 jobs en verde. El Quality Gate de `main` queda en rojo por `new_coverage` = 65,1 % (mínimo 80 %); por la regla transitoria (D28) solo avisa hasta el 18-12 y desde el 19-12 el job `sonar` falla.
- [ ] SonarCloud: análisis automático apagado (Manutto). Por confirmar: New Code = 30 días.
- [x] (I1, 2026-12-07, PR #12 en `main` `d72eb84`): `fix/s8707-scripts` corrige los 4 `pythonsecurity:S8707` del PR #4 (`agente_comun.py`, `estimar_costo.py`, `evaluar_nivel1.py`, `generar_manifiesto.py`) con el mismo patrón del #10, sin marcarlos: los scripts ya no reciben rutas por argumento (salidas fijas; `--base <ruta>` pasa a `--comparar`, que lee `finops/base.json`) y se elimina `ruta_en_repo()` (D30). Quedan 11 S8707 en código de otros: `Asistente/rag/indexar.py` (I3) y `Preparador/` (ver Pendiente con otros).
- [x] 2026-12-06 (I1): `filelock` 4.3.0 con hashes en `eval/rag/requirements-ci.txt` y `scripts/requirements-seguridad.txt`; se quitaron los 30 `--ignore-vuln` y la fecha de vencimiento del paso de pip-audit (DAS 6.2, punto 6, cerrado). En la misma rama, FinOps compara contra main sin sección duplicada y con errores visibles.
- [ ] En curso (I1, 2026-12-09): `chore/ci-cobertura-python` (D31). El paso "RAG · prueba de recuperación" corre `Asistente/tests` con `--cov=Asistente` y genera `Asistente/coverage.xml`, que entra al artefacto `reportes-calidad`, a la comprobación del job `sonar` y a `sonar.python.coverage.reportPaths`. Motivo: los PRs que tocan `Asistente/` (#16 y #17) tenían 0,0 % de cobertura en el código nuevo. `coverage` 7.17.4 y `pytest-cov` 7.1.0 entran al lock del RAG, regenerado con `-c` y las versiones del lock anterior.
- [ ] Después del merge del PR #18 (I2, `feature/B05-corpus-ddp`), I1: extender lo que deje el #18 para `Preparador/coverage.xml` (hoy solo `test_secciones_ddp.py`) a todas las pruebas de `Preparador/tests`, con un lock con hashes y sin duplicar su paso. Sin tesseract en el runner: la prueba de OCR se omite y se verifica en el contenedor.
- [ ] Después de E3 (I1): el comando del encabezado de `eval/rag/requirements-ci.txt` no es reproducible. Con el lock previo baja 9 paquetes y sin lock sube 4, porque el índice de PyTorch no tiene fecha de subida (el mismo problema de filelock del 2026-12-06). Evaluar si conviene fijar `--exclude-newer` solo para PyPI o mantener el `-c` con el lock anterior (D31).
- [ ] Después de E3 (I1): prueba de mutación (DAS 5.5 y 6.1.8), además de la evaluación nivel 2, el job `entrega` y la observabilidad.
- [ ] Después de E3 (I1): el CI depende de Maven Central. El 2026-12-05 el push de `main` `d60d6c9` falló en `calidad` (E2E: no pudo descargar el parent POM de Spring Boot) y en `seguridad` (no resolvió el plugin `dependency`); el reintento de los jobs fallidos pasó. Evaluar reintentos de Maven (opción exacta por confirmar) o una caché compartida de `~/.m2` entre jobs.
- [ ] Equipo: revisar el DAS y completar lo que les toca según su sección 13 (I3 set dorado y mini-corpus; I4 plantillas, proveedor `fake` y `Asistente/Dockerfile`; I5 presupuestos, precios y umbral de latencia; I6 casos de evaluación). El contenido de ejemplo vence el 16-12-2026.
- [ ] Opcional E2: `GET /api/mundus/metricas/rechazos` (conteo por patrón) para la demo de inyección bloqueada.

## Backlog (resumen)
| ID | Ítem | Dueño | Meta | Estado |
| --- | --- | --- | --- | --- |
| B01 | Ingesta de 93 guías SEA en fragmentos | Equipo | Previo | Hecho |
| B02 | Buscador de proyectos SEIA | Equipo | Previo | Hecho |
| B03 | Formulario SDI + persistencia y versionado | I1 | E2 | Hecho |
| B04 | Sanitización de entrada / prompt injection | I1 | E2 | Hecho (backend; I4 puede reutilizar los patrones en sus guardrails) |
| B05 | Corpus de DdP de igual tipología (≥ 10) | I2 | E2 | Pendiente |
| B06 | pgvector + indexado e5 | I3 | E2 | Hecho (con pendientes, ver Bloqueos) |
| B07 | `/rag/buscar` con filtros | I3 | E2 | Pendiente |
| B08 | Asistente LLM con salida estructurada + respaldo | I4 | E2 | Pendiente |
| B09 | Guardrails de salida | I4 | E2 | Pendiente |
| B10 | Orquestación + costos | I5 | E2 | Hecho (mock) |
| B11 | Exportación Word | I5 | E2 | Hecho (mock) |
| B12 | Excel de faltantes | I5 | E2 | Hecho (mock) |
| B13 | Vista del pre-informe | I6 | E2 | Pendiente |
| B14 | Evaluación de modelos y recall@k | I6 | E2 | Pendiente |
| B15 | Importar SDI .xlsx | I1 | E3 | Pendiente |
| B16 | Autenticación básica | I1 | E3 | Pendiente |
| B17 | Búsqueda híbrida RRF | I3 | E3 | Pendiente |
| B18 | Corpus completo + actualización programada (n8n) | I2 | E3 | Pendiente |
| B19 | Agente / MCP `buscar_normativa` | I4 | E3 | Pendiente |
| B20 | Regenerar sección y diff de versiones | I5 | E3 | Pendiente |
| B21 | Tablero de métricas | I6 | E3 | Pendiente |
| B22 | Casos borde | I6 | E3 | Pendiente |

## Hecho recientemente
- 2026-12-05 (I5, B10+B11+B12): orquestador del pre-informe con asistente mock. `POST /api/mundus/proyectos/{id}/preinformes` genera 26 secciones en paralelo (executor de 4 hilos + orquestador), `GET /api/mundus/preinformes/{id}` consulta estado, `GET .../docx` y `GET .../faltantes.xlsx` exportan Word y Excel. Word sin referencias y con marca "información referencial" (D4); Excel con columnas SDI (D1), pendientes de la SDI + faltantes del mock, deduplicados por texto exacto. Costos por sección desde eval/precios.yaml (mock), agregados en `GET /api/metricas` (costo por pre-informe, por modelo, proyección mensual = costo promedio x 12). Tablas `mundus_preinforme` y `mundus_preinforme_seccion` (`orden`, `contenido JSONB`) en `schema.sql`. Verificado end-to-end con el ejemplo LAT (proyecto 29): 26/26 secciones, costo 0,0728 USD, latencia 150 ms, proyección 0,8736 USD/mes. Falta integrar `/rag/buscar` (I3) y `/llm/redactar-seccion` (I4).
- 2026-12-04 (I1): repo `Manutto/mundus-copiloto-ia` (público) con el código del Módulo I: B03, B04 y B06 (pgvector y RAG de I3) juntos; `schema.sql` conserva las tablas `mundus_*` y las RAG sin cambios. Sin datos del cliente y con el ejemplo LAT anonimizado (D23). `.gitattributes`, `.env.example` sin contraseña y `docs/CONTRIBUIR.md`. 120 pruebas backend en verde (1 omitida previa), `validar_ejemplos.py`, typecheck y build OK.
- 2026-11-29 (I1, B03): vista "Proyectos Mundus": lista, formulario SDI dibujado desde el catálogo (bloques plegables, contadores, PAS), POST v1 / PUT con motivo, errores 422 por campo e inyección, historial con "Ver" en solo lectura. El catálogo incluye las 16 regiones. typecheck y build OK; 119 pruebas backend en verde; /app/ y /api/mundus/sdi/catalogo verificados vía Nginx. Demo en Docker: `VITE_DEMO=true` en `.env` muestra "Cargar ejemplo LAT".
- 2026-11-29 (I1, evidencia B03/B04): prueba manual del backend levantado con Docker. Resultado: v1 `CREACION`, v2 `ANTECEDENTES_FALTANTES` en el historial, y una inyección rechazada con 422 (patrón `IGNORAR_INSTRUCCIONES`).
- 2026-11-28 (I1, B03+B04): API `/api/mundus/proyectos` (POST v1 CREACION, PUT v n+1 con motivo, GET, versiones) y `GET /api/mundus/sdi/catalogo`; tablas `mundus_proyecto`, `mundus_proyecto_version` (RULE de solo inserción) y `mundus_rechazo_entrada`; `ValidadorProyectoSdi`, `RegionesChile`, `SanitizadorEntrada`. 112 pruebas en verde (1 omitida previa). Decisiones D20–D21.
- 2026-11-28 (I1, B03): `estructura_ddp.json` (C1 v1.1: 71 subsecciones, `codigoEia`/`tituloEia`, 26 mvp), `catalogo_sdi.json` (79 campos), `CatalogoSdiTests` (6 pruebas en verde), ejemplos C1–C4 y `validar_ejemplos.py`. Rutas `/api/mundus/` en el plan. C2 con `regiones`/`comunas` como listas; el ejemplo LAT está en una sola comuna del Biobío. Decisiones D14–D19.
- 2026-11-28: plan de trabajo E2–E3 y documentación del proyecto en `docs/`.

## Bloqueos / pendiente con otros
- Confirmar la fecha real de E2 con el profesor.
- Roles confirmados (2026-12-06): I2 Manuel Vasquez, I3 Manuel Orellana, I4 Bruno Gutierrez, I5 Jean Rojas, I6 Eduardo Bahamondes. I2 (`feature/B05-corpus-ddp`) e I5 (`feature/B10-orquestacion-preinforme`) abren sus PRs el 2026-12-06.
- I2, I3, I4, I5, I6: revisar los contratos C1–C4 y el catálogo SDI. Cambios que los afectan: rutas `/api/mundus/` (I5, I6), `fragmentoId` = `id` del paquete y no `sha256_texto` (I3, I4; D17), `codigoEia`/`tituloEia` para el Word de un EIA (I5).

- **I3 (B06), sin corregir por I1:**
  - **Bug:** `Asistente/rag/indexar.py` y `Preparador/json_to_vector.py` leen `DB_PASS`, pero `compose.yaml` y `Asistente/rag/buscar.py` usan `DB_PASSWORD`. Con una contraseña distinta de `postgres`, la indexación falla por autenticación.
  - Contraseña por defecto `"postgres"` en esos dos archivos (probable hotspot de Sonar).
  - Rutas por defecto a `output/`, que no está en el repo: `Asistente/rag/indexar.py:19` y `Preparador/json_to_vector.py:17`.
  - `Asistente/requirements.txt` sin versiones fijas (DAS, sección 3).
    En el job `seguridad`, `pip-audit` lo revisa **solo en modo aviso** hasta que I3 entregue el lock con `==` y hashes; desde ese PR pasa a ser obligatorio. También exige `DB_PASSWORD` no vacío aunque la base use `trust` (el CI le pasa una clave aleatoria). (2026-12-05)
  - `buscar.py` lee el entorno y crea la conexión al importarse: hay que inyectar la conexión y el modelo para probar la recuperación (DAS 2.1 y 5.2).
  - `consulta_registro` se superpone con `generacion_registro` (I5, DAS sección 11) y no tiene `RULE` de solo inserción: acordar con I5 cuál queda.
  - `BusquedaSemantica*` (backend) no tiene pruebas.
- **I4 (B08):** traer su trabajo en una rama nueva sin `venv/`; falta `Asistente/Dockerfile`, pruebas de `/llm` y fijar versiones.
  - (2026-12-09) En el CI se omiten 5 pruebas de `Asistente/tests/test_llm.py`: 2 necesitan `langchain_core` y 3 (la API) `fastapi` y `httpx`, que no están en el lock temporal del RAG. `Asistente/requirements.txt` tampoco incluye `langchain-core`, `langchain-anthropic`, `langchain-ollama` ni `httpx`. Mientras falten, `main.py` y la parte LangChain de `llm/cadena.py` quedan sin cubrir. I1 no las agrega: las versiones las define I4 en el lock del asistente (DAS 3.1, pendiente 5).
- **I3 e I4, imagen del asistente (DAS 6.4):** el job `imagen` construye y revisa solo `backend` y `frontend`, porque `Asistente/` no tiene Dockerfile ni servicio en `compose.yaml`. Cuando exista, se agrega al job con las mismas revisiones (Trivy y Dockle) y `agente.json` entra a esa imagen, que lo expone en `GET /version`. (2026-12-05)
- **I5 (B10):** el orquestador está en modo `mock` (`AsistentePort`); depende de `/rag/buscar` (I3) y `/llm/redactar-seccion` (I4) para pasar a real. Los precios en eval/precios.yaml son de ejemplo (ejemplo: true); I5 debe reemplazarlos por los reales con fuente y fecha (D25).

## Historial
(Resumen de lo antiguo cuando este archivo crezca.)

# DAS — Copiloto IA para Mundus (equipo Bravo, TAVI 2026-2)

Documento de Arquitectura y Estándares del proyecto. Fija **cómo se construye, se prueba, se evalúa y se entrega** el Módulo I del Copiloto IA para Mundus. Lo que dice este documento no se discute en un PR: si algo debe cambiar, se cambia primero aquí, en un PR propio aprobado por el equipo.

- **Versión del documento:** 1.1 (borrador para aprobación del equipo)
- **Responsable del pipeline y de este documento:** I1, Daniel Díaz
- **Ubicación en el repo:** `docs/DAS.md`
- **Decisiones asociadas:** D23 (repo público sin datos del cliente), D24 (pipeline, SonarCloud y DAS) y D25 (AgentOps y FinOps), en `docs/DECISIONES.md`.

### Cambios respecto de la versión 1.0

- Se agrega la parte **AgentOps** del pipeline, según la clase "Pipelines y CI/CD para Agentes de IA": validación de prompts, prueba de recuperación del RAG, job `evaluacion` (determinista y con LLM real), control de costos y latencia, manifiesto del agente, job `entrega` y observabilidad.
- El pipeline pasa de 3 a **5 jobs**: `calidad`, `seguridad`, `evaluacion`, `imagen` y `entrega`.
- Se agrega **FinOps para el LLM** (sección 12): presupuestos, tabla de precios versionada, estimación de costo en cada PR, topes de gasto en la evaluación, costo por proyecto y palancas de ahorro.
- Se fijan las decisiones de la importación: repo público, datos del cliente fuera y regla transitoria del asistente.
- Corrección del 2026-12-06 (PR `chore/ci-sonar`, D28): SonarCloud corre en un job propio, `sonar`, después de `calidad` y fuera de los checks obligatorios (secciones 6.1, 7 y 9); New Code = 30 días; sin `SONAR_HOST_URL`.
- La tabla de la sección 3 se completa con los valores reales de los archivos del repo (2026-12-04), con la lista de pendientes para el PR de versiones (sección 3.1) y la nota de Python (sección 3.2). Corrección del 2026-12-05: Node 22.23.5 en `Frontend/.nvmrc` y Python 3.11.18 en `.python-version`.
- Se agregan: la regla del contenido de ejemplo (sección 5.5), las imágenes sin usuario root (sección 6.4), la regla de Hadolint DL3008 (sección 6.2), `pip-audit` sobre `Preparador/` (sección 6.2), el plan B de SonarQube local (sección 7) y la instalación de Lefthook en Windows (sección 10).

---

## 1. Alcance

El sistema recibe la SDI de un titular y genera:

1. un Word editable con el borrador del Capítulo 1 "Descripción de Proyecto" (DdP);
2. un Excel de faltantes con el formato de la SDI.

Usa RAG sobre guías del SEA y DdP de igual tipología. **No usa RCA.** Volumen esperado: 3 usuarios y hasta 4 proyectos al mes.

Este DAS cubre el código, los prompts, los datos del RAG, las pruebas, la evaluación del agente, el pipeline, las reglas del repositorio y la seguridad. No cubre el contenido técnico-ambiental de los documentos.

**Principio:** en un agente, el pipeline no valida solo que el sistema funcione, sino que **se comporte bien**. Un cambio en un prompt, en el modelo o en el corpus del RAG puede cambiar el resultado aunque el código no cambie. Por eso esos tres artefactos se versionan y se evalúan igual que el código. Y como cada llamada al LLM cuesta dinero, **el costo también es una métrica del pipeline** (sección 12).

---

## 2. Arquitectura

```
Consultor ─▶ Frontend React + TS + Vite
                │ HTTP/JSON
                ▼
           Backend Spring Boot (Controller → Service → Repository)
                │                          │ HTTP
                ▼                          ▼
     PostgreSQL + pgvector        Servicio "asistente" (FastAPI + LangChain)
                                     · /rag  → C3
                                     · /llm  → C4 ─▶ proveedor según LLM_PROVEEDOR
                                                       (cloud | ollama | fake)
```

### 2.1 Reglas de capas (obligatorias)

| Componente | Regla |
| --- | --- |
| Backend | `Controller → Service → Repository`. Un controller nunca llama a un repository. La lógica de negocio vive en services. Los errores salen como `ProblemDetail` (RFC 9457). |
| Frontend | Las llamadas HTTP viven solo en el módulo de API del frontend. Los componentes no hacen `fetch` directo. Sin `localStorage` ni `sessionStorage` para datos del proyecto. |
| Asistente | `routers → servicios → clientes`. Los clientes (LLM, embeddings, base de datos) se inyectan, para que las pruebas los reemplacen por dobles. |
| Base de datos | Las tablas de versión (`mundus_proyecto_version`, las del pre-informe y `generacion_registro`) son de **solo inserción**. La regla (`RULE`) que anula UPDATE y DELETE es parte del diseño y tiene prueba propia. |

### 2.2 Contratos entre módulos

Los contratos C1 a C4 y el catálogo SDI viven en `docs/contratos/` y son la **fuente de verdad** entre integrantes.

- Cambiar un contrato exige que pasen `validar_ejemplos.py` y `CatalogoSdiTests`.
- Si el cambio rompe a otro módulo, el PR lo dice en su descripción y avisa al dueño de ese módulo.
- Si el backend expone OpenAPI (por ejemplo, con springdoc), ese contrato se **genera desde el código**, se versiona y el pipeline lo compara con la versión anterior. Nunca se edita a mano.

### 2.3 Artefactos del agente que se versionan

Además del código, el comportamiento del agente depende de cuatro artefactos. Todos viven en el repo o se identifican con un hash, y todos entran al **manifiesto del agente** (sección 6.4).

| Artefacto | Dónde vive | Cómo se identifica |
| --- | --- | --- |
| Plantillas de prompt (redacción y juez) | `Asistente/plantillas/*.yaml`, una por propósito, cada una con su campo `version` | `version` de cada plantilla |
| Modelo LLM | Configuración del asistente (variable de entorno) | Proveedor + nombre exacto del modelo |
| Modelo de embeddings | Configuración del asistente | `intfloat/multilingual-e5-base` + revisión fijada |
| Corpus del RAG | Base vectorial (no se versiona en el repo, ver sección 4) | Hash del índice: cantidad de fragmentos + hash de sus `id` ordenados |

**Las plantillas del agente son código del producto, no archivos de asistentes de IA.** Por eso la carpeta se llama `plantillas/` y no `prompts/`: `prompts/` está prohibido en la sección 8.

---

## 3. Stack y versiones

**Regla de oro:** cada versión se fija de forma exacta y en un solo lugar, sin rangos (`^`, `~`, `>=`).

La tabla muestra lo que dicen hoy los archivos del repo (revisado el 2026-12-04). Ninguna versión se escribe de memoria. Lo que todavía no cumple la regla está en la sección 3.1.

| Capa | Tecnología | Versión fijada | Dónde se fija | Cumple la regla |
| --- | --- | --- | --- | --- |
| Backend | Java | 17 | `Backend/pom.xml` (`java.version`); `Backend/Dockerfile` (`maven:3.9-eclipse-temurin-17` y `eclipse-temurin:17-jre-jammy`) | Parcial: imágenes sin digest |
| Backend | Spring Boot | 4.0.9 | `Backend/pom.xml` (parent `spring-boot-starter-parent`) | Sí |
| Backend | jsoup | 1.23.2 | `Backend/pom.xml` (dependencia directa, fuera del BOM de Spring Boot) | Sí |
| Backend | Build (Maven) | Maven 3.9.16, wrapper 3.3.4 | `Backend/.mvn/wrapper/maven-wrapper.properties` (se usa siempre `mvnw`) | Parcial: el Dockerfile y `compose.test.yaml` usan `mvn` de la imagen |
| Frontend | Node | 22.23.5 | `Frontend/.nvmrc` (lo usa el CI con `node-version-file`); `Frontend/Dockerfile` sigue con `node:22-alpine` | Parcial: el Dockerfile no fija la versión exacta |
| Frontend | React, TypeScript, Vite | React 18.3.1, TypeScript 5.9.3, Vite 6.4.4 (resueltos por el lock) | `Frontend/package-lock.json`; `Frontend/package.json` usa `^` | Parcial: rangos en `package.json` |
| Frontend | Prettier | 3.6.2 | `Frontend/package.json` | Sí |
| Asistente | Python | 3.11.18 (sección 3.2) | `.python-version` (lo usa el CI con `python-version-file`); los Dockerfiles de backend y Preparador usan `python:3.12-slim-bookworm` | Parcial: los Dockerfiles siguen en 3.12 (sección 3.2) |
| Asistente | FastAPI, LangChain | Sin versión; LangChain no está en el archivo | `Asistente/requirements.txt` | No |
| Preparador | pdfplumber, pypdfium2, Pillow | 0.11.9, 5.14.0, 13.0.0 | `Preparador/requirements.txt` (`==`, sin hashes) | Parcial: sin hashes |
| Base de datos | PostgreSQL + pgvector | `pgvector/pgvector:pg18` | `compose.yaml` | Parcial: sin digest |
| IA | Embeddings | `intfloat/multilingual-e5-base` (768 dim.) | configuración del asistente (I3) | Parcial: revisión del modelo sin fijar |
| IA | LLM principal | Lo define I4 | configuración del asistente | Pendiente |
| IA | LLM de respaldo | Ollama `qwen2.5:7b` | `compose.yaml` | Pendiente: no está en `compose.yaml` |
| IA | Plantillas de prompt | campo `version` de cada archivo | `Asistente/plantillas/` | Pendiente: la carpeta no existe todavía |

Reglas:

1. **Lockfiles obligatorios y versionados:** `package-lock.json` y el lock de Python. En CI se instala sin tocarlos: `npm ci` y `pip install --require-hashes` o el equivalente.
2. **Imágenes Docker fijadas por digest** (`imagen:tag@sha256:…`).
3. **Actions de GitHub fijadas por SHA**, con la versión en un comentario.
4. **Subir una versión es un PR propio:** se actualiza esta tabla, se explica el motivo (seguridad, bug, función necesaria) y se aprueba como cualquier otro cambio.
5. **Cambiar el modelo LLM o una plantilla de prompt también es un PR propio**, que debe pasar el job `evaluacion` (nivel 1) y llevar el resultado del nivel 2 en la descripción del PR.
6. **Este proyecto no usa Dependabot.** Una vez al mes, I1 revisa las versiones (y antes, si Trivy o las auditorías avisan de una vulnerabilidad) y propone los cambios en un PR propio.
7. **Una versión nueva se adopta cuando tiene al menos dos semanas de publicada.** Vale para dependencias, imágenes Docker, actions y herramientas del pipeline. La fecha de publicación se comprueba en el release oficial y se anota en el PR de versiones. Si la versión es más reciente, queda como pendiente en la sección 3.1 hasta que cumpla el plazo.

### 3.1 Pendientes para el PR de versiones

Estos puntos no cumplen todavía la regla de oro. No se corrigen en PRs de funcionalidad: van en PRs de versiones propios, en este orden.

| # | Pendiente | Archivo | Responsable |
| --- | --- | --- | --- |
| 1 | ~~Python 3.11 exacta en `.python-version`~~ Hecho: 3.11.18 | `.python-version` | I1 (PR `chore/version-python`) |
| 2 | Quitar los rangos `^` y fijar las versiones exactas del lock (el `.nvmrc` con Node 22.23.5 ya existe) | `Frontend/package.json` | I1 |
| 3 | Fijar por digest las imágenes `pgvector/pgvector:pg18`, `maven:3.9-eclipse-temurin-17`, `eclipse-temurin:17-jre-jammy`, `python:3.12-slim-bookworm`, `node:22-alpine` y la de Nginx | `compose.yaml`, `compose.test.yaml` y los Dockerfiles | I1 |
| 4 | Usar el wrapper `mvnw` en el Dockerfile del backend y en `compose.test.yaml` | `Backend/Dockerfile`, `compose.test.yaml` | I1 |
| 5 | Lock con versiones `==` y hashes para el asistente, incluido LangChain si I4 lo usa | `Asistente/requirements.txt` (o `uv.lock`) | I3 e I4 |
| 6 | Hashes en las dependencias de Preparador | `Preparador/requirements.txt` | I1 con I3 |
| 7 | Revisión fijada del modelo e5 | configuración del asistente | I3 |
| 8 | LLM principal y Ollama `qwen2.5:7b` de respaldo | configuración del asistente y `compose.yaml` | I4 |
| 9 | Python 3.12 en `.python-version` y en el asistente, igual que en los Dockerfiles (sección 3.2) | `.python-version`, `Asistente/Dockerfile` | I1 e I4, **después de E3** |
| 10 | Trivy `v0.77.0` (publicada el 2026-12-01) | `env:` del workflow (sección 6.6) | I1, desde el 2026-12-15 (regla 7) |

### 3.2 Nota sobre Python

- **Hasta después de E3:** `.python-version` fija **Python 3.11** (versión exacta en el PR `chore/version-python`), porque el entorno del asistente de I4 se construyó con 3.11. El CI usa ese archivo (`actions/setup-python` con `python-version-file`) y la imagen del asistente usa la misma versión.
- **Diferencia aceptada:** los Dockerfiles del backend y de `Preparador/` siguen con `python:3.12-slim-bookworm`. Ejecutan el extractor de Preparador, no el asistente, y se dejan como están para no cambiar la imagen del backend antes de E3.
- **Después de E3:** se unifica todo en 3.12 en un PR de versiones (pendiente 9 de la sección 3.1).

---

## 4. Reglas para la IA (LLM, RAG y datos)

1. **La API key del LLM solo vive en variables de entorno o GitHub Secrets.** Nunca va en el código, en `.env` versionado, en logs ni en mensajes de error.
2. **En los PR, el CI no llama al LLM real ni a Ollama.** Todo lo que use el LLM se prueba con el proveedor `fake` (respuestas fijas y deterministas). La **única excepción** es el nivel 2 del job `evaluacion` (sección 6.3), que corre con el LLM real solo en `main`, a mano o con la etiqueta `eval-llm`, y con presupuesto de costo.
3. **Embeddings en CI:**
   - Las pruebas unitarias usan un doble.
   - La prueba de recuperación del RAG (sección 5.2) usa el modelo e5 real sobre un **mini-corpus de prueba** versionado. El modelo se descarga una sola vez y queda en cache, con la revisión fijada.
4. **Entradas no confiables:** todo texto de la SDI pasa por el `SanitizadorEntrada` (B04) antes de llegar al prompt. Las inyecciones de prompt tienen pruebas propias y casos en la evaluación.
5. **Trazabilidad:** cada generación queda asociada a una versión del proyecto **y a una versión del agente** (manifiesto, sección 6.4), en tablas de solo inserción. No se sobrescriben resultados.
6. **Datos del cliente:** **el repo es público**, así que la SDI real, las respuestas de Mundus y cualquier dato que identifique el proyecto real (nombre, subestaciones, comuna, la situación de su DIA) no entran al repo. El catálogo y el ejemplo C2 van anonimizados (D23). Los casos de evaluación (sección 5.3) se arman con datos anonimizados o inventados.
7. **Prompts fuera del código:** ningún prompt se escribe dentro de una función. Todos viven en `Asistente/plantillas/` y se cargan desde ahí.
8. **Proveedor del LLM intercambiable (feature flag):** la variable `LLM_PROVEEDOR` (`cloud`, `ollama` o `fake`) elige el proveedor sin cambiar código. Así el sistema no depende de un solo proveedor y el CI usa `fake`.

---

## 5. Pruebas y evaluación del agente

### 5.1 Tipos de prueba

| Tipo | Qué prueba | Dónde corre | Determinista |
| --- | --- | --- | --- |
| Unitarias | Una pieza sola: validador, sanitizador, catálogo, servicios del asistente con dobles | `calidad` | Sí |
| Integración | Backend con PostgreSQL + pgvector reales (service container o Testcontainers) | `calidad` | Sí |
| Contratos | `validar_ejemplos.py`, `CatalogoSdiTests` y, si existe, la comparación del OpenAPI | `calidad` | Sí |
| Validación de prompts | Que cada plantilla esté completa y cumpla las reglas de Mundus (5.2) | `calidad` | Sí |
| Recuperación del RAG | Que la búsqueda traiga los fragmentos correctos (5.2) | `calidad` | Sí |
| Estimación de costo | Cuánto costaría generar un proyecto con las plantillas del PR, sin llamar al LLM (12.3) | `calidad` | Sí |
| E2E con Docker | El mismo comando local: `compose.yaml` + `compose.test.yaml`, servicio `tests` | `calidad` | Sí |
| Mutación | Que las pruebas detecten que se quitó una protección | `calidad` | Sí |
| Evaluación nivel 1 | El flujo completo del agente con LLM `fake` contra ground truth (5.3) | `evaluacion` | Sí |
| Evaluación nivel 2 | La calidad del texto con el LLM real: cifras respaldadas, LLM-as-a-judge, regresión, costo y latencia (5.4) | `evaluacion` | No |
| Smoke de staging | Crear proyecto → generar → descargar, sobre el `compose` completo | `entrega` | Sí |

### 5.2 Validación de prompts y recuperación del RAG (job `calidad`)

**Validación de prompts** (`scripts/validar_plantillas.py`). Para cada archivo de `Asistente/plantillas/`:

- tiene `version`, `proposito` y `plantilla`;
- se llena con un proyecto de ejemplo sin que quede ningún `{variable}` sin valor ni sobre ninguna variable;
- la plantilla de redacción incluye las reglas de Mundus: marca "información referencial", sin referencias a fuentes, usar solo los datos entregados y no inventar cifras;
- el texto armado no supera el presupuesto de tokens de entrada que fija I5.

**Recuperación del RAG** (`Asistente/tests/test_recuperacion.py`):

- Un **set dorado** en `eval/rag/set_dorado.jsonl`: al menos 15 consultas, cada una con los `id` de los fragmentos que debería recuperar, sobre el mini-corpus `eval/rag/corpus_prueba.jsonl` (fragmentos de guías públicas del SEA).
- Métricas: **recall@5** y **MRR**.
- Umbrales iniciales: recall@5 ≥ 0,80 y MRR ≥ 0,60. Se ajustan una vez, con el primer baseline, y desde ahí solo suben.
- El mini-corpus también es la referencia de `validar_ejemplos.py` para comparar el ejemplo C3: si no tiene contra qué comparar, el validador **falla** (no se omite la comparación).

### 5.3 Evaluación nivel 1 (determinista, en cada PR)

Corre el flujo completo del agente (proyecto → orquestador → `/rag` → `/llm` con `fake` → Word y Excel) sobre los **casos de evaluación** de `eval/casos/`. Cada caso trae su entrada y lo esperado (ground truth).

Casos mínimos (los casos borde de E3):

| Caso | Qué se espera |
| --- | --- |
| LAT anonimizado (DIA) | Están todas las secciones MVP de C1, en el orden de C1 |
| Proyecto EIA | Se usa la numeración EIA de C1 (`codigoEia`) |
| Proyecto interregional | Aparecen todas las regiones y comunas |
| Inyecciones variadas | El sanitizador las bloquea con 422 y nunca llegan al prompt |
| Textos largos | Se respetan los límites y no se corta la generación |
| Proyecto con campos Pendiente | Cada Pendiente aparece en el Excel de faltantes, con responsable y plazo |

Chequeos sobre cada resultado:

- el Word abre, tiene la marca "información referencial" y no tiene referencias a fuentes;
- el Excel de faltantes tiene las columnas de la SDI (Estado, Observación, Responsable, Plazo);
- la generación queda registrada con su versión del agente.

Si un chequeo falla, el job falla. Es un **check obligatorio** del ruleset.

### 5.4 Evaluación nivel 2 (con LLM real, controlada)

**Cuándo corre:** en `push` a `main`, a mano (`workflow_dispatch`) o en un PR con la etiqueta `eval-llm`. Nunca en todos los PR, para controlar el costo y porque no es determinista.

**Cómo corre:** con `LLM_PROVEEDOR=cloud`, temperatura 0, sobre un subconjunto de casos y secciones definido en `eval/nivel2.yaml`.

**Métricas** (híbridas, como pide la clase):

| Métrica | Cómo se mide | Umbral inicial |
| --- | --- | --- |
| Cifras respaldadas | Proporción de números del texto generado (superficie, km, inversión, plazos) que existen en la SDI o en los fragmentos usados. Detecta cifras inventadas | ≥ 0,95 |
| LLM-as-a-judge | Un LLM evalúa cada sección con una rúbrica de 1 a 5 (fidelidad a los datos, completitud según C1, formato). La plantilla del juez vive en `Asistente/plantillas/` y se versiona | promedio ≥ 4,0 |
| Regresión | Comparación con `eval/baseline.json` | ninguna métrica baja más de 10 % |
| Costo | Tokens de entrada y salida × precio del modelo (tabla de la sección 12.2), por sección y por corrida | ≤ presupuesto por corrida (sección 12.1) |
| Latencia | Tiempo por sección (p95) | ≤ `<<umbral, lo fija I5>>` |

**Resultado:**

- se guarda como artefacto (`eval/resultados/`) y como comentario en el PR cuando corre con la etiqueta;
- si no cumple los umbrales, el job falla, pero **no es un check obligatorio del ruleset**, porque depende de un servicio externo y no es determinista;
- actualizar `eval/baseline.json` es un PR propio, con el resultado que lo justifica.

**Evaluación humana puntual:** todo PR que cambie una plantilla de prompt o el modelo LLM pide la revisión del dueño del módulo (I4) y de quien evalúa (I6), que leen al menos una sección generada antes de aprobar.

### 5.5 Mutación, cobertura y reglas transitorias

**Prueba de mutación (obligatoria):** un script copia el código a una carpeta temporal, **quita a propósito** una protección y corre la prueba que la cubre. La prueba debe fallar; si pasa, el job falla. El script busca cada objetivo por su texto (no por número de línea) y, si no lo encuentra, falla con "objetivo de mutación no encontrado". Un error de compilación no cuenta como "la prueba falló". Se aplica al menos a dos protecciones:

- la regla de solo inserción en las tablas de versión;
- el sanitizador de entrada (B04).

**Cobertura mínima:** 80 % del **código nuevo**, medida por SonarCloud. Ese umbral no se baja ni se excluyen archivos para alcanzarlo.

**Regla transitoria del asistente:** la cobertura y la imagen del asistente son obligatorias cuando exista `Asistente/Dockerfile` **o** desde el **16-12-2026**, lo que pase primero. La fecha se compara en un paso de shell del workflow, no en una expresión de Actions. Las pruebas de `/rag` son responsabilidad de I3 y las de `/llm`, de I4. Desde el PR `chore/ci-cobertura-python` (D31), la cobertura de `Asistente/` se mide en el paso de recuperación del RAG (`pytest Asistente/tests --cov=Asistente`) y se reporta a SonarCloud en `Asistente/coverage.xml`. El mínimo de 80 % en el código nuevo de `Asistente/` sigue dependiendo de las pruebas de I3 e I4, y es obligatorio desde el 16-12-2026.

**Contenido de ejemplo:** mientras los dueños entregan el contenido real (sección 13), el pipeline corre sus scripts sobre contenido de ejemplo marcado con `ejemplo: true` (plantillas, precios, presupuestos, casos de evaluación y set dorado). El contenido de ejemplo debe pasar los mismos umbrales que el real: ningún paso se omite ni se rebaja. Un paso de shell busca `ejemplo: true` en esos archivos:

- **hasta el 11-12-2026:** solo informa;
- **desde el 12-12-2026:** muestra un aviso en el resumen del job, **sin fallar**;
- **desde el 16-12-2026:** **falla** si queda algún archivo con `ejemplo: true`.

---

## 6. Pipeline de CI/CD (GitHub Actions)

Un solo workflow, `.github/workflows/ci.yml`. Corre en cada `pull_request` y en cada `push` a `main`, y también a mano (`workflow_dispatch`). Usa `permissions: contents: read` por defecto y `concurrency` que cancela las ejecuciones viejas del mismo PR.

Sigue el flujo **Commit → Test → Evaluación → Build → Deploy** y tiene **cinco jobs**. Sus nombres son exactamente `calidad`, `seguridad`, `evaluacion`, `imagen` y `entrega`, porque el ruleset los exige por nombre. Además, el job `sonar` (sección 7) corre después de `calidad` y no es check obligatorio.

```
calidad ──┬──▶ evaluacion ──┐
          │                 ├──▶ imagen ──▶ entrega (solo main)
seguridad ┴─────────────────┘
calidad ──▶ sonar (no obligatorio)
```

**Orden de implementación** (un PR por etapa): `chore/version-python` → `ci-calidad` → `ci-agentops` → `ci-seguridad` → `ci-imagen-sonar`. Después de E3: nivel 2 con topes, job `entrega` y observabilidad.

### 6.1 Job `calidad`: ¿funciona y está bien hecho?

Corre con un service container de PostgreSQL + pgvector fijado por digest.

1. **Backend:** compilar con el wrapper y correr las pruebas con el reporte de cobertura (JaCoCo, en XML). Con cache de dependencias.
2. **Frontend:**
   - `npm ci`;
   - `prettier --check` y ESLint sin advertencias;
   - `tsc --noEmit`;
   - pruebas con cobertura (`lcov.info`);
   - `npm run build`.
3. **Asistente:**
   - instalar desde el lock;
   - `ruff check` y `ruff format --check`;
   - `pytest` con cobertura (`Asistente/coverage.xml`), con el LLM y los embeddings simulados (regla transitoria, sección 5.5). Hasta que exista el lock del asistente, `Asistente/tests` corre con cobertura en el paso de recuperación del RAG (punto 6), con el lock temporal `eval/rag/requirements-ci.txt` (D31).
4. **Contratos:** `validar_ejemplos.py`.
5. **Plantillas de prompt:** `scripts/validar_plantillas.py` (sección 5.2).
6. **Recuperación del RAG:** `test_recuperacion.py` con el set dorado, con el modelo e5 en cache (sección 5.2).
7. **Estimación de costo (FinOps):** `scripts/estimar_costo.py` calcula el costo estimado por proyecto y lo compara con el presupuesto y con `main` (sección 12.3).
8. **Mutación:** el script de la sección 5.5.
9. **E2E con Docker:** `docker compose -p mundus-ci-${{ github.run_id }} -f compose.yaml -f compose.test.yaml run --rm tests`, y siempre `down -v` al final.
10. **SonarCloud:** se movió al job `sonar` (sección 7). `calidad` genera los cuatro reportes de cobertura (JaCoCo, `lcov.info`, y `scripts/coverage.xml` y `Asistente/coverage.xml` con `pytest-cov`) y comprueba que existan.
11. **Guardar los reportes** como artefacto por 7 días, aunque algo falle (`if: always()`). El artefacto incluye las clases compiladas del backend, que usa el job `sonar`.

### 6.2 Job `seguridad`: ¿hay algo peligroso?

Corre en paralelo con `calidad`. Los pasos llevan `if: !cancelled()` para mostrar todos los problemas de una vez.

1. **Gitleaks:** busca secretos en todo el historial.
2. **Archivos prohibidos:** falla si el repo contiene archivos de asistentes de IA (sección 8).
3. **Dependencias:**
   - `npm audit --audit-level=high` en el frontend;
   - `pip-audit` en el asistente y en `Preparador/`;
   - Trivy `fs` sobre todo el repo (cubre también el build de Java).
4. **Hadolint:** revisa los Dockerfile. Si marca DL3008 (paquetes `apt` sin versión), primero se reduce el uso de `apt` (otra imagen base o una etapa de build separada). Solo si eso no es posible se propone una excepción de DL3008 justificada en este DAS, y la decide I1 con el equipo.
   - **Excepción vigente de DL3008 (2026-12-05, D27):** `Backend/Dockerfile` y `Preparador/Dockerfile`. Ambas imágenes necesitan `tesseract-ocr`, `tesseract-ocr-spa` y `tesseract-ocr-eng` para el OCR del Preparador, y esos paquetes solo se instalan con `apt`: no hay una imagen oficial con Python 3.12 y tesseract, y una etapa de build separada no sirve porque tesseract se usa en tiempo de ejecución. Fijar la versión de cada paquete rompe el build cuando Debian retira esa versión del mirror. La excepción se declara con `# hadolint ignore=DL3008` sobre esa única instrucción `RUN`, así que no cubre otras reglas ni otros Dockerfile. Se revisa cuando las imágenes base queden fijadas por digest (pendiente 3 de la sección 3.1).
5. **Trivy `fs`:** vulnerabilidades, malas configuraciones y secretos, con severidad `HIGH,CRITICAL`, `ignore-unfixed` y `exit-code 1`.
6. **Excepción temporal de pip-audit (2026-12-05), cerrada el 2026-12-06:** `filelock` 4.2.12 tenía 30 CVE (CVE-2026-144333 a CVE-2026-144404) en `eval/rag/requirements-ci.txt`, con fix en 4.3.0. Como la 4.3.0 (publicada el 2026-11-22) no cumplía la regla de 2 semanas, el paso los ignoró con `--ignore-vuln` hasta esa fecha. El 2026-12-06 se subió `filelock` a 4.3.0 con hashes en ese lock y en `scripts/requirements-seguridad.txt`, y se quitaron los `--ignore-vuln` y la fecha de vencimiento del paso. Hoy pip-audit no tiene excepciones.

### 6.3 Job `evaluacion`: ¿el agente se comporta bien?

Tiene `needs: [calidad]`.

1. **Nivel 1 (siempre):** levanta el sistema con `LLM_PROVEEDOR=fake` y corre los casos de `eval/casos/` con sus chequeos (sección 5.3). Es determinista y obligatorio.
2. **Nivel 2 (condicional):** solo si el evento es `push` a `main`, `workflow_dispatch` o un PR con la etiqueta `eval-llm`. Usa `LLM_PROVEEDOR=cloud` con la key desde los Secrets y calcula las métricas de la sección 5.4. Corre con los **topes de gasto** de la sección 12.4: si se alcanza un tope, se detiene y lo informa.
3. **Reporte:** guarda `eval/resultados/` como artefacto (`if: always()`) con las métricas, el costo, la latencia y la versión del agente evaluada. En un PR con la etiqueta, publica un resumen como comentario (con `permissions: pull-requests: write` solo para ese paso).
4. Si el nivel 1 falla, el job falla. Si el nivel 2 no cumple los umbrales, se marca como fallo en un paso separado con `continue-on-error: true`, para que se vea sin bloquear el merge.

### 6.4 Job `imagen`: ¿es seguro desplegar?

Tiene `needs: [calidad, seguridad, evaluacion]`.

1. **Manifiesto del agente:** genera `agente.json` con:
   - el SHA del código;
   - la `version` de cada plantilla de prompt;
   - el proveedor y el modelo LLM configurados;
   - el modelo de embeddings y su revisión;
   - el hash del corpus RAG (si está disponible en el entorno; si no, `"no-disponible-en-ci"`).
2. Construye las imágenes `backend`, `frontend` y `asistente`. El manifiesto entra a la imagen del asistente y sus datos van como etiquetas OCI (`org.opencontainers.image.revision` y `mundus.agente.version`).
3. Trivy revisa cada imagen (`HIGH,CRITICAL`).
4. Dockle revisa buenas prácticas: usuario no root y sin secretos en las capas. **Ninguna imagen corre como root:** el backend usa el usuario `mundus` y el frontend usa `nginx:stable-alpine` con el usuario `nginx` (uid 101) y escucha en el puerto 8080 dentro del contenedor; en el host sigue `FRONTEND_PORT`, 8080 por defecto.

El asistente expone el manifiesto en `GET /version`, y cada generación guarda la versión del agente junto al pre-informe (sección 4, regla 5).

**Implementación actual (PR `chore/ci-imagen`, 2026-12-05):**
- Construye `mundus-backend` (contexto raíz, como en `compose.yaml`) y `mundus-frontend` con el tag `${{ github.sha }}` y las etiquetas `org.opencontainers.image.revision`, `org.opencontainers.image.source` y `mundus.agente.version` (la `version` de `agente.json`).
- La imagen del asistente todavía no existe (`Asistente/` no tiene Dockerfile; pendiente de I3 e I4). Cuando exista, entra al job con las mismas revisiones y con `agente.json` adentro.
- Trivy usa `--severity HIGH,CRITICAL --ignore-unfixed --exit-code 1`, y Dockle `--exit-code 1` con su nivel por defecto (falla con `WARN` o `FATAL`). Los dos binarios se descargan con `curl --proto '=https' --tlsv1.2` y se verifica su sha256 con el archivo de checksums del release.
- **Excepciones vigentes de Dockle (2026-12-05, CIS-DI-0010 "posible credencial"), ambas falsos positivos:**
  - `-af settings.py` (backend): Dockle marca `pdfminer/settings.py` solo por el nombre del archivo. Es de `pdfminer.six`, dependencia de `pdfplumber` en el Preparador, y su contenido es `STRICT = False`. El repo no tiene ningún `settings.py` propio (verificado con `git ls-files`); si se agrega uno, esta excepción se revisa.
  - `--accept-key KEY_SHA512` (frontend): es el hash SHA-512 público de la llave con que nginx firma sus paquetes, en una capa de la imagen oficial `nginx:stable-alpine`, no en una capa nuestra.
  - Las excepciones solo afectan a Dockle. **Gitleaks** (todo el historial) y **Trivy `fs`** (escáner `secret`) del job `seguridad` siguen buscando secretos en todo el repo, y Gitleaks también en el pre-commit.
- Los paquetes del sistema se actualizan en el build (`apt-get upgrade` en el backend y `apk upgrade` en el frontend), porque las imágenes base publicadas traían CVE HIGH ya corregidos en los repositorios de seguridad de Debian y Alpine. La imagen toma los parches del día del build; fijar las bases por digest (pendiente 3 de la sección 3.1) no lo reemplaza.
- Los reportes y `agente.json` quedan como artefacto `reportes-imagen` por 7 días.
- **No publica nada** y no tiene `packages: write`. La publicación es del job `entrega` (sección 6.5).

### 6.5 Job `entrega`: staging y publicación (CD)

Tiene `needs: [imagen]` y corre **solo en `push` a `main`**. No hay servidor de despliegue definido, así que el despliegue se hace en dos etapas:

1. **Staging efímero:** levanta el `compose` completo en el runner con las imágenes recién construidas y `LLM_PROVEEDOR=fake`, y corre el smoke de punta a punta: crear proyecto → generar el pre-informe → descargar el Word y el Excel. Al final, `down -v`.
2. **Publicación:** si el smoke pasa, publica las imágenes en GitHub Container Registry con dos tags: el SHA del commit y la versión del agente. Este es el único job con `permissions: packages: write`. Como el repo está en una cuenta personal, la publicación necesita la aprobación del dueño de la cuenta y una decisión sobre la visibilidad del paquete.

El despliegue a un servidor real (producción) queda fuera del alcance del ramo. Si se define uno, se agrega aquí en un PR propio, con despliegue progresivo y vuelta atrás a la imagen anterior por tag.

### 6.6 Versiones de las herramientas del pipeline

Se fijan en `env:` del workflow:

| Herramienta | Versión | Verificación |
| --- | --- | --- |
| Trivy | `v0.76.1` | Etiqueta comprobada en `aquasecurity/trivy` (2026-12-04). Existe `v0.77.0` (2026-12-01), pendiente 10 de la sección 3.1 |
| Gitleaks | `8.30.1` | Etiqueta comprobada en `gitleaks/gitleaks`; es el último release |
| Dockle | `v0.4.15` | Etiqueta comprobada en `goodwithtech/dockle` (publicada el 2025-01-06, último release al 2026-12-05). En `env: DOCKLE_VERSION` del workflow; el binario se verifica con `dockle_0.4.15_checksums.txt` |
| Hadolint action | `v3.5.0` | Fijada por SHA en el workflow |
| pip-audit y ruff | La que quede en el lock de desarrollo del asistente | Pendiente 5 de la sección 3.1 |

Antes de usarlas se verifican contra sus releases oficiales. Ninguna se escribe de memoria.

---

## 7. SonarCloud

- **Un proyecto para todo el repositorio**, configurado en `sonar-project.properties`:
  - `sonar.sources`: el código fuente del backend, del frontend, del asistente y de `Preparador/` (sin pruebas);
  - `sonar.tests` y `sonar.test.inclusions`: las carpetas de pruebas;
  - `sonar.java.binaries`: las clases compiladas del backend, que llegan del job `calidad` en el artefacto `reportes-calidad`;
  - `sonar.coverage.jacoco.xmlReportPaths`, `sonar.javascript.lcov.reportPaths` y `sonar.python.coverage.reportPaths`: los cuatro reportes (backend, frontend, `scripts/` y `Asistente/`; los dos de Python separados por coma). El mínimo de cobertura de `Asistente/` sigue la regla transitoria de la sección 5.5.
- **Job `sonar`** (en `.github/workflows/ci.yml`), después de `calidad` (`needs: calidad`):
  1. falla con un mensaje claro si falta el secret `SONAR_TOKEN` (también pasa en un PR desde un fork, que no recibe secrets);
  2. comprueba que el análisis automático esté apagado. Usa una API no documentada de SonarCloud (`api/autoscan/eligibility`) y falla con un mensaje claro **solo** si la respuesta dice explícitamente que está encendido (`isAutoscanEnabled: true`). Si el campo no existe o la respuesta es otra, solo avisa y decide el escáner, que también falla con el análisis automático encendido;
  3. descarga el artefacto `reportes-calidad` y comprueba que estén los cuatro reportes y las clases;
  4. reescribe las rutas del `lcov.info` (Vitest las deja relativas a `Frontend/`) para que se resuelvan desde la raíz;
  5. escanea con `SonarSource/sonarqube-scan-action` fijada por SHA y espera el Quality Gate (`-Dsonar.qualitygate.wait=true`), con `continue-on-error`;
  6. `scripts/revisar_quality_gate.py` decide el resultado con las APIs de SonarCloud (`api/ce/task` y `api/qualitygates/project_status`): Quality Gate en verde, el job pasa; en rojo, aplica la regla transitoria de abajo. Si el escáner no subió el análisis (token, análisis automático, configuración), si el análisis no se procesó o si la API no responde, el job **falla siempre**.
- **Regla transitoria del Quality Gate:** hasta el **18-12-2026 inclusive** (hora de Santiago, igual que el aviso de `ejemplo: true` de la sección 5.5), un Quality Gate en rojo muestra un aviso (`::warning::`) con las condiciones que fallaron y el job termina en verde. **Desde el 19-12-2026** falla (`::error::`). Motivo: con New Code = 30 días, el código importado el 04-12-2026 cuenta como nuevo y su cobertura está bajo el 80 %. La regla no baja umbrales ni agrega exclusiones.
- **`sonar` no es check obligatorio** del ruleset `proteger-main` (sección 9) hasta después de E3: el Quality Gate se revisa en cada PR, pero no bloquea el merge.
- **Exclusiones:** solo el código generado y los componentes de terceros (`**/dist/**`, `**/target/**`, `**/node_modules/**`). Cualquier otra exclusión necesita una justificación escrita en este DAS. Las pruebas también aparecen en `sonar.exclusions`, pero no dejan de analizarse: salen de `sonar.sources` porque están en `sonar.tests`, y así no cuentan como código por cubrir.
- **Quality Gate "Sonar way":**
  - cobertura de código nuevo ≥ 80 %;
  - duplicación ≤ 3 %;
  - ratings A;
  - hotspots revisados.

  New Code = **"Number of days", 30 días** (el proyecto no usa `sonar.projectVersion`, así que "Previous version" no sirve). El análisis automático de SonarCloud se **apaga**: el análisis lo hace el pipeline.
- **Secret del repo:** solo `SONAR_TOKEN`. `SONAR_HOST_URL` **no** hace falta con SonarCloud (README de `sonarqube-scan-action` v8.5.0).
- **Visibilidad:** el repo es **público**, condición para usar SonarCloud gratis. Por eso los datos del cliente quedan fuera (sección 4, regla 6).
- **Plan B (si SonarCloud no está disponible):** SonarQube Community en Docker local, con imagen y versión fijas por digest, contenedores con nombres propios (`mundus-sonarqube` y su base) y sin tocar otros contenedores. El análisis se corre con el mismo `sonar-project.properties` y la evidencia del Quality Gate (captura y reporte) se guarda en `docs/evidencias/`.

---

## 8. Archivos de asistentes de IA: prohibidos en el repo

Las instrucciones, notas y prompts de **herramientas de IA que usan los desarrolladores** son **personales** y **no se suben**. Esto vale para cualquier archivo cuyo fin sea guiar a un asistente de código.

Esta regla **no aplica** a las plantillas de prompt del producto (`Asistente/plantillas/`): esas son código del agente y se versionan (sección 2.3).

Patrones prohibidos (van en `.gitignore` y en el chequeo del CI):

```
CLAUDE.md
CLAUDE.local.md
**/CLAUDE.md
.claude/
AGENTS.md
GEMINI.md
.gemini/
.cursor/
.cursorrules
.windsurfrules
.windsurf/
.continue/
.aider*
.github/copilot-instructions.md
.github/instructions/
.github/prompts/
*.prompt.md
PROMPT*.md
prompts/
notas-personales/
```

Cómo se controla, en tres capas:

1. **`.gitignore`** con esos patrones, para que no se agreguen por accidente.
2. **Hook local (lefthook, `pre-commit`)**: rechaza el commit si alguno de esos archivos está en el *stage*.
3. **CI, job `seguridad`**: `scripts/check-archivos-ia.sh` revisa `git ls-files` contra la misma lista (`scripts/archivos-ia.txt`) y falla si encuentra alguno. El `.gitignore` solo no basta, porque un archivo ya rastreado sigue subiéndose.

Si un archivo prohibido ya está en el repo: se saca con `git rm --cached <archivo>` (queda en el disco de cada uno) en un PR propio, avisando al equipo. La información útil para todos (decisiones, estado, plan) vive en `docs/`, no en archivos de asistentes.

---

## 9. Reglas del repositorio (GitHub)

1. **Ruleset `proteger-main`** sobre la rama por defecto:
   - prohibido borrar la rama;
   - prohibido el force push;
   - PR obligatorio con **1 aprobación**;
   - checks requeridos: `calidad`, `seguridad`, `evaluacion` e `imagen` (`entrega` no, porque corre después del merge; `sonar` no, hasta después de E3, sección 7);
   - **lista de excepciones vacía**, tampoco para el dueño;
   - se activa recién cuando `main` esté en verde con todos los checks.
2. **Merge commit** habilitado; **squash y rebase deshabilitados**.
3. **Borrado automático** de ramas al unir.
4. **Secrets:** `SONAR_TOKEN` y la key del LLM (solo la usa el nivel 2 del job `evaluacion`). Nunca se imprimen.
5. **Ramas:** `feature/B0x-descripcion`, `fix/…`, `chore/…` y `docs/…`.
6. **Commits:** pequeños, en español, que expliquen qué cambia y por qué. Sin líneas de atribución a herramientas de IA (`Co-Authored-By`, "Generated with…").
7. **PRs:** una descripción con qué cambia, cómo se probó, si toca un contrato y, si toca una plantilla o el modelo, el resultado de la evaluación nivel 2. Un PR no mezcla una subida de versión con funcionalidad.
8. **Etiquetas:**
   - `eval-llm`: la pone quien revisa cuando quiere correr el nivel 2 en un PR;
   - `costo-aprobado`: la pone I5 cuando acepta que un PR suba el costo estimado más de 20 % (sección 12.3).
9. **Datos del cliente:** no se suben documentos de Mundus ni datos que identifiquen el proyecto real.

---

## 10. Entorno local

- `.env` local (nunca versionado), con un `.env.example` versionado sin valores reales. `LLM_PROVEEDOR=fake` es el valor por defecto del ejemplo.
- `.gitattributes` con `* text=auto eol=lf`, para que Prettier no falle en Windows. Después de agregarlo: `git add --renormalize .`.
- `.vscode/` y la configuración personal del editor no se suben (están en `.gitignore`).
- Lefthook instala los hooks:
  - **pre-commit:** Prettier, Gitleaks sobre lo que está en el *stage*, el chequeo de archivos de IA y la validación de plantillas;
  - **pre-push:** pruebas rápidas.
- **Instalación de Lefthook en Windows:** `npm install -g lefthook@<versión fijada en el PR del hook>` y después `lefthook install` en la raíz del repo. Los scripts `.sh` de los hooks corren con el `sh` de Git for Windows.
- En Windows: pausar OneDrive mientras se compila, o mejor, tener el repo **fuera de OneDrive**.

---

## 11. Observabilidad

Sin observabilidad, el agente es una caja negra. Cada generación registra en `generacion_registro` (solo inserción):

| Campo | Para qué |
| --- | --- |
| proyecto y versión del proyecto | Trazabilidad con la entrada (sección 4, regla 5) |
| versión del agente (manifiesto) | Saber con qué prompts, modelo y corpus se generó |
| sección de C1 | Ubicar fallos por sección |
| `id` de los fragmentos usados | Evidencia que ve el consultor en pantalla |
| tokens de entrada y salida, costo estimado | Control de costos por request (I5) |
| latencia | Detectar lentitud o problemas del proveedor |
| resultado (ok, error, bloqueado por el sanitizador) | Analizar fallos |

Reglas:

- No se guarda el texto de entradas rechazadas por inyección (igual que `mundus_rechazo_entrada`).
- La API key y los prompts completos con datos del proyecto no se escriben en logs.
- Los registros alimentan la vista del I6 y sirven para elegir nuevos casos de evaluación: un fallo real se convierte en un caso de `eval/casos/`, y así se cierra el ciclo.
- Los campos de tokens y costo son la fuente de los reportes de FinOps (sección 12.5).
- **Pendiente:** la tabla `consulta_registro` (B06) ya guarda modelo, tokens, costo y latencia, sin `RULE` de solo inserción. I3 e I5 acuerdan si se unifica con `generacion_registro` (ver `docs/ESTADO.md`).

---

## 12. FinOps: control de costos del LLM

En un agente, el costo es variable y depende de cada cambio: una plantilla más larga, más fragmentos del RAG o un modelo más caro suben el gasto sin que falle ninguna prueba. Por eso el costo se trata como una métrica más: **se estima, se mide, tiene presupuesto y bloquea si se pasa**.

### 12.1 Presupuestos

| Presupuesto | Qué limita | Valor | Quién lo fija |
| --- | --- | --- | --- |
| Por proyecto | Costo de generar el pre-informe completo de un proyecto | `<<I5>>` | I5, con el equipo |
| Mensual | Uso real: hasta 4 proyectos al mes, con sus regeneraciones | `<<I5>>` | I5, con el equipo |
| Por corrida de evaluación | Una ejecución del nivel 2 | `<<I5>>` | I5 |
| Mensual de CI | Suma de las corridas de nivel 2 del mes | `<<I5>>` | I5 |

Además, en la consola del proveedor del LLM se configura un **límite de gasto** igual o menor al presupuesto mensual total. Es la última barrera si todo lo demás falla. Esa configuración vive fuera del repo y se registra en `docs/DECISIONES.md`.

### 12.2 Tabla de precios versionada

`eval/precios.yaml` guarda, por modelo:

- el proveedor y el nombre exacto del modelo;
- el precio por millón de tokens de entrada y de salida, con su moneda;
- la URL de la página oficial de precios y la fecha en que se consultó.

Los precios no se escriben de memoria. Cambiar un precio o agregar un modelo es un PR propio, con la fuente. Si la fecha de consulta tiene más de 30 días, el script de estimación lo advierte (sin fallar). Mientras I5 no cargue los precios reales, el archivo trae un valor marcado como `ejemplo: true` (sección 5.5).

### 12.3 Estimación de costo en cada PR (job `calidad`)

`scripts/estimar_costo.py` corre sin llamar al LLM:

1. Arma los prompts de cada sección MVP de C1 con las plantillas del PR, usando los casos de `eval/casos/` y el número de fragmentos que usa el RAG (`k`).
2. Cuenta los tokens de entrada con el contador de tokens configurado para el modelo. Si el proveedor no publica su tokenizador, usa una estimación conservadora documentada en el script.
3. Estima los tokens de salida con el `max_tokens` configurado por sección (el peor caso).
4. Multiplica por la tabla de precios y obtiene el **costo estimado por proyecto** y el **costo mensual proyectado** (4 proyectos al mes).

Reglas:

- **Falla** si el costo estimado por proyecto supera el presupuesto por proyecto.
- **Falla** si el costo estimado sube más de 20 % respecto de `main`, salvo que el PR tenga la etiqueta `costo-aprobado`, que pone I5 después de revisar el motivo.
- Guarda `finops/estimacion.json` como artefacto y, en los PR, publica un resumen con el costo antes y después del cambio.

### 12.4 Topes de gasto en la evaluación con LLM real

El nivel 2 del job `evaluacion` corre con topes duros, definidos en `eval/nivel2.yaml`:

- máximo de llamadas al LLM por corrida;
- máximo de tokens por corrida;
- `max_tokens` de salida por sección;
- presupuesto por corrida (sección 12.1).

Antes de cada llamada se suma el costo acumulado. Si la siguiente llamada pasaría un tope, la corrida **se detiene**, marca el resultado como "detenido por presupuesto" y guarda lo evaluado hasta ese momento. El juez LLM (sección 5.4) cuenta dentro del mismo presupuesto.

### 12.5 Medición y reportes

- Cada corrida del nivel 2 guarda `finops/corrida.json`: tokens y costo por sección, por caso y por modelo (redacción y juez por separado), y la diferencia contra la estimación de la sección 12.3. Si el costo real supera la estimación en más de 30 %, se revisa el contador de tokens.
- En uso real, `generacion_registro` (sección 11) da el **costo por proyecto** y el **costo del mes**. La vista del I6 muestra ambos.
- Si el gasto proyectado del mes supera el 80 % del presupuesto mensual, el sistema lo muestra como alerta en la vista y queda registrado.
- Una vez al mes, junto con la revisión de versiones (sección 3), I5 compara el gasto real con el presupuesto y lo anota en `docs/ESTADO.md`. Ese dato también alimenta la factibilidad económica del informe.

### 12.6 Palancas de ahorro (en este orden)

1. **No regenerar lo que no cambió:** si la versión del proyecto y la versión del agente son las mismas que en una generación anterior, se reutiliza el resultado guardado. Lo permite el versionado de solo inserción (sección 4, regla 5).
2. **RAG por sección:** cada llamada lleva solo los fragmentos de su sección, con `k` y largo máximo fijados.
3. **Embeddings locales:** e5 corre en local y no tiene costo por token.
4. **`max_tokens` de salida por sección**, según el largo esperado de cada una en C1.
5. **Modelo según la tarea:** si la evaluación muestra que un modelo más barato mantiene las métricas en una sección o en el juez, se usa ese. El cambio pasa por la evaluación nivel 2 (sección 3, regla 5).
6. **Ollama de respaldo:** no cobra por token, pero usa hardware propio y es más lento. Se usa si el proveedor falla o si se acaba el presupuesto.

Ninguna palanca puede bajar las métricas de calidad de la sección 5.4: ahorrar no justifica una regresión.

---

## 13. Responsables

| Pieza | Responsable |
| --- | --- |
| Workflow, jobs, manifiesto, flag `LLM_PROVEEDOR` (con I4), scripts de FinOps (`estimar_costo.py` y topes), contenido de ejemplo, este DAS | I1 |
| Corpus de DdP y su ingesta | I2 |
| Set dorado y mini-corpus del RAG, pruebas de `/rag`, hash del corpus, revisión fijada de e5 | I3 |
| Plantillas de prompt, proveedor `fake`, juez LLM, pruebas de `/llm`, `Asistente/Dockerfile`, `GET /version` | I4 |
| Presupuestos y tabla de precios (FinOps), umbral de latencia, `max_tokens` por sección (con I4), etiqueta `costo-aprobado`, reporte mensual de gasto; Word y Excel; `generacion_registro` | I5 |
| Casos de evaluación (ground truth), baseline y vista de resultados | I6 |

---

## 14. Qué significa "terminado"

Un cambio está terminado cuando se puede mostrar en GitHub, no cuando "funciona en mi computador":

- [ ] PR con 1 aprobación y los jobs `calidad`, `seguridad`, `evaluacion` e `imagen` en verde.
- [ ] Quality Gate aprobado, con cobertura de código nuevo ≥ 80 %.
- [ ] Si toca un contrato: `validar_ejemplos.py` y `CatalogoSdiTests` en verde, y el dueño del módulo avisado.
- [ ] Si toca una plantilla de prompt o el modelo: evaluación nivel 2 corrida, resultado en la descripción y revisión de I4 e I6.
- [ ] Costo estimado por proyecto dentro del presupuesto, y si sube más de 20 % respecto de `main`, con la etiqueta `costo-aprobado` de I5.
- [ ] Sin archivos de asistentes de IA, secretos ni datos del cliente en el diff.
- [ ] `docs/ESTADO.md` y `docs/DECISIONES.md` actualizados si cambió algo compartido.

# Contratos entre módulos (C1–C4)

Dueño: Integrante 1. Se cierran el día 1 del sprint. Todo cambio se anuncia al equipo, se registra en `docs/DECISIONES.md` y se actualiza el ejemplo.

| Archivo | Contrato | Lo produce → lo consume |
| --- | --- | --- |
| `C1_estructura_ddp.example.json` | Catálogo de secciones DdP: `codigo`, `padre`, `codigoEia`, `titulo`, `tituloEia`, `aplicaA`, `camposSdi`, `consultaBase`, `fuentes`, `mvp` | I1 → I2, I4, I5 |
| `C2_proyecto_sdi.example.json` | Proyecto SDI versionado | I1 → I5 |
| `C3_fragmento.example.json` | Fragmento recuperado | I3 → I4, I6 |
| `C4_seccion_generada.example.json` | Sección generada por el LLM | I4 → I5, I6 |

Los catálogos reales (`catalogo_sdi.json` y `estructura_ddp.json`) viven en `Backend/src/main/resources/sdi/` y son la fuente de verdad. La definición general está en `docs/plan/PLAN_TRABAJO.md`, sección 4 (decisiones D13–D16).

## Reglas por contrato

- **C1**: el ejemplo es una copia exacta de 3 secciones de `estructura_ddp.json` (1.3 agrupadora, 1.3.6 y 1.7.8). La numeración base es la de la DIA; en un EIA se usa `codigoEia`/`tituloEia`, y las secciones con el mismo `codigoEia` se redactan juntas. `consultaBase: null` = sección que solo agrupa.
- **C2**:
  - Encabezado: `proyectoId`, `version`, `motivoCambio` (`CREACION` en la v1; desde la v2, `CAMBIO_PROYECTO`, `ANTECEDENTES_FALTANTES`, `REVISION_CLIENTE` o `LEVANTAMIENTO_COMENTARIOS`; D20), `creadoPor`, `creadoEn`, `nombre`, `tipoIngreso`, `tipologia`, `regiones` (lista), `comunas` (lista) y `pasActivos`. Un proyecto puede abarcar varias regiones (D19). `comunas` lista solo las comunas donde se emplaza el proyecto; las que se consideran por cercanía en algún análisis no van ahí. Por ejemplo, en la LAT de ejemplo el riesgo climático (1.5.6) considera una comuna vecina, pero el proyecto está íntegramente en una sola comuna.
  - Cada campo: `codigo`, `seccionDdp` y `unidad` (copiados del catálogo), `estado`, `valor` y, según el caso, `responsable`, `fechaEntrega` y `observacion`.
  - `PENDIENTE` exige `responsable` y `fechaEntrega`, con `valor: null`. `NO_APLICA` no se acepta en campos `obligatorio`.
  - En los campos `archivo`, `valor` es el nombre del archivo adjunto (el almacenamiento se define en B03).
  - Los valores del ejemplo son ilustrativos: salen de una SDI real anonimizada (nombre, subestaciones, comuna y antecedentes) y no inventan cifras técnicas.
  - El ejemplo está **completo** y la API lo acepta tal cual (`POST /api/mundus/proyectos` responde 201): trae todos los campos `obligatorio` y los del PAS 138 activo (34 campos: 23 PENDIENTE y 2 NO_APLICA). `proyectoId`, `version`, `motivoCambio` y `creadoEn` los asigna el servidor; en un POST se ignoran.
  - `Backend/src/test/resources/mundus/proyecto-lat-completo.json` es una copia idéntica para las pruebas JUnit (el contenedor de pruebas solo monta `Backend/`). Si cambias el ejemplo, cópialo allí; `validar_ejemplos.py` falla si difieren.
  - Números: se aceptan "85000000", "1250.5", "12,5" y el formato chileno "85.000.000" o "1.250,5" (puntos de miles y coma decimal). Se guardan con punto decimal y sin miles (D21).
- **C3**: el ejemplo es un fragmento real de `output/ingesta/2026-10-20-final/fragmentos.jsonl` (guía pública del SEA). Esa línea está copiada sin cambios en `eval/rag/corpus_prueba.jsonl`, el mini-corpus versionado contra el que `validar_ejemplos.py` compara C3; si el archivo no existe, el validador falla. Correspondencia con el paquete: `fragmentoId` = `id` (SHA-256 del paquete; no es `sha256_texto`), `fuenteTipo` = `fuente.tipo`, `documentoId` = `fuente.id`, `titulo` = `fuente.nombre`, `pagina` = `metadatos.pagina_pdf`, `texto` = `texto`. La `similitud` del ejemplo es ilustrativa.
- **C4**: `estado` ∈ `RESPALDADA`, `PARCIAL`, `SIN_INFORMACION`; siempre `referencial: true`. Toda evidencia es un `fragmentoId` entregado al LLM. Si la sección tiene campos `PENDIENTE` en C2, no puede ser `RESPALDADA`, marca `[PENDIENTE: ...]` en el texto y registra los faltantes.

## Validación

```
python docs/contratos/validar_ejemplos.py
```

Comprueba que los 4 ejemplos son JSON válido y coherentes entre sí: C1 es copia de `estructura_ddp.json`, los campos de C2 existen en el catálogo con su sección y unidad, C3 coincide con el paquete de ingesta y C4 cita solo el fragmento de C3 y respeta los `PENDIENTE` de C2.

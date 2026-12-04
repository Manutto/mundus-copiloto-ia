# Corrección de ingesta: columnas ID con fórmulas

El índice oficial del SEA del 20-03-2026 contiene `IDGuía` e `IDCrit` como celdas con fórmulas `ROW() - ROW(...)`. Aunque se muestra un número, `DataFormatter` de Apache POI devuelve por defecto el texto de la fórmula si no hay evaluador.

En `SeaCatalogoExcel`, habilitamos `formatter.setUseCachedValuesForFormulaCells(true)` para tomar el valor calculado guardado dentro del `.xlsx`, sin depender de recalcular referencias estructuradas de tablas.

## Validación rápida

1. Reiniciar Spring Boot.
2. `Invoke-RestMethod -Method Post -Uri "http://localhost:8080/api/guias/sincronizar"`
3. `Invoke-RestMethod -Uri "http://localhost:8080/api/guias/resumen"`
4. Si vuelve a fallar, consultar `GET /api/guias/sincronizaciones` y revisar el mensaje del último registro.

El archivo de prueba del SEA tiene 65 guías y 28 criterios. Los IDs son relativos a sus tablas; si una guía se inserta o reordena, estos IDs calculados pueden cambiar. Para el versionado posterior conviene usar una identidad documental más estable (URL, resolución y nombre normalizado) y conservar los IDs de origen como metadatos.

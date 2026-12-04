# Corrección del error HTTP 500 al cargar el catálogo en el visor

## Causa

El método `SeaRepositorio.listar()` generaba una consulta con filtros opcionales de esta forma:

```sql
WHERE (? IS NULL OR tipo_documento = ?)
  AND (? IS NULL OR LOWER(vigencia) = LOWER(?))
```

Cuando el visor llamaba a `/api/guias` sin filtros, los primeros parámetros eran `null`. PostgreSQL no podía inferir el tipo del parámetro `$1`, produciendo `org.postgresql.util.PSQLException: ERROR: no se pudo determinar el tipo del parámetro $1`.

## Cambio

`listar()` ahora construye solo las cláusulas para los filtros proporcionados, y pasa sus valores como parámetros JDBC preparados. No concatena ningún texto de usuario en SQL. Cuando no se especifican filtros, consulta todos los registros presentes con `LIMIT ?`.

## Prueba en IntelliJ

1. Conserva la base de datos existente. No es necesaria ninguna migración ni volver a descargar PDF.
2. Reinicia `PptestApplication` para recompilar las clases nuevas.
3. Abre `http://localhost:8080/api/guias?limite=100`. Debe devolver el arreglo de 93 registros existentes.
4. Prueba `http://localhost:8080/api/guias?tipo=GUIA` (65 registros) y `http://localhost:8080/api/guias?tipo=CRITERIO` (28 registros), suponiendo que el catálogo no se ha actualizado.
5. Abre `http://localhost:8080/visor.html`, selecciona una guía y revisa el JSON y texto extraído.

Prueba opcional en PowerShell:

```powershell
(Invoke-RestMethod 'http://localhost:8080/api/guias?limite=100').Count
(Invoke-RestMethod 'http://localhost:8080/api/guias?tipo=GUIA').Count
(Invoke-RestMethod 'http://localhost:8080/api/guias?tipo=CRITERIO').Count
```

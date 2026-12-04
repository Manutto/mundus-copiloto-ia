# Corrección de fragmentos #page=N en URLs oficiales del SEA

El Excel incluye PDF con enlaces como `https://sea.gob.cl/.../documento.pdf#page=3`. El fragmento sirve para abrir una página en el visor del navegador y **no pertenece al archivo PDF**. La validación anterior lo rechazaba.

`SeaPdfDescarga.validarUrl()` ahora elimina el fragmento antes de validar que el host sea `sea.gob.cl` o `www.sea.gob.cl`. Mantiene los controles HTTPS, normalización de enlaces HTTP históricos a HTTPS, bloqueo de hosts no oficiales y límite de tamaño de descarga.

## Actualización

Reemplaza únicamente `src/main/java/com/mundusTest/pptest/ingesta/SeaPdfDescarga.java` o abre todo este proyecto y arráncalo como de costumbre. No borres ni reinicies las tablas o el contenedor de PostgreSQL.

## Reintentar solo pendientes

```powershell
$lote = Invoke-RestMethod -Method Post -Uri "http://localhost:8080/api/guias/pdf/lotes?modo=PENDIENTES"
Invoke-RestMethod -Uri "http://localhost:8080/api/guias/pdf/lotes/$($lote.lote_id)" | Format-List *
Invoke-RestMethod -Uri "http://localhost:8080/api/guias/pdf/lotes/$($lote.lote_id)/detalles?estado=ERROR"
```

El modo `PENDIENTES` omite documentos con una versión actual guardada en PostgreSQL, así que los 84 procesados previamente no deben descargarse otra vez. Si los nueve restantes se procesan correctamente, el lote nuevo debería mostrar `nuevas=9`, `ya_procesados=84`, `errores=0`, `total=93`.

Se probó la compilación aislada de `SeaPdfDescarga` con Java 21 y seis casos de validación de URLs. No se ha ejecutado una compilación Maven completa ni una descarga real en PostgreSQL desde este entorno.

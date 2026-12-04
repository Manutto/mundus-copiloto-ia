# Correccion de enlaces HTTP antiguos del SEA

El indice del SEA incluye algunos enlaces historicos de guias con esquema `http://`,
aunque el mismo documento puede consultarse con `https://`.

## Cambio

`SeaPdfDescarga.validarUrl` acepta solo los hosts oficiales `sea.gob.cl` y
`www.sea.gob.cl` y convierte `http://` a `https://` **antes** de emitir la
peticion. No habilita descargas HTTP. Las redirecciones se vuelven a validar,
y no se permiten dominios externos ni URLs con credenciales o fragmentos.

## Probar

1. Iniciar PostgreSQL y Spring Boot en IntelliJ.
2. Ejecutar:

   ```powershell
   Invoke-RestMethod -Method Post -Uri "http://localhost:8080/api/guias/GUIA/3/procesar-pdf" | Format-List *
   ```

3. Verificar las primeras dos paginas:

   ```powershell
   Invoke-RestMethod -Uri "http://localhost:8080/api/guias/GUIA/3/pdf/paginas?desde=1&limite=2" | ConvertTo-Json -Depth 10
   ```

4. Repetir el paso 2: si el PDF sigue siendo identico, deberia responder `SIN_CAMBIOS`.

## Limites

La aplicacion mantiene el limite `SEA_PDF_MAX_BYTES` (30 MiB por defecto).
No se ha ejecutado una prueba completa contra PostgreSQL y el SEA en este entorno.
Si el SEA redirige a otro dominio externo, la validacion rechazara la descarga
y habra que evaluar ese destino explicitamente.

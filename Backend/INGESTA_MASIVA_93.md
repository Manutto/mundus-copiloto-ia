# Procesamiento masivo de PDF del SEA (sin LLM)

## Qué hace

El endpoint POST `/api/guias/pdf/lotes` inicia una ejecución **asíncrona** de un solo hilo. El navegador o PowerShell reciben rápidamente el ID del lote; el servidor procesa un documento a la vez. El catálogo es la fuente de URLs y solo se descargan los documentos **presentes en el último índice**.

Dos modos disponibles:

- `PENDIENTES` (predeterminado): omite PDFs con una versión actual en PostgreSQL. Es el modo recomendado para la primera carga y para volver a intentar un lote con fallos.
- `VERIFICAR_TODOS`: descarga nuevamente cada PDF para comprobar su SHA-256. Conserva versiones; `SIN_CAMBIOS` no vuelve a extraer el texto. Útil para verificar si algún documento del SEA fue reemplazado sin cambiar el índice.

La versión ya procesada `GUIA/3` permanecerá en PostgreSQL. `PENDIENTES` la marcará `YA_PROCESADO`.

## Pasos

1. Mantener PostgreSQL encendido y reiniciar la aplicación con este proyecto.
2. Confirmar que `/api/guias/resumen` muestra los 93 registros.
3. Ejecutar en PowerShell:

   ```powershell
   $lote = Invoke-RestMethod -Method Post -Uri "http://localhost:8080/api/guias/pdf/lotes?modo=PENDIENTES"
   $lote
   ```

4. Durante el procesamiento consultar:

   ```powershell
   Invoke-RestMethod "http://localhost:8080/api/guias/pdf/lotes/$($lote.lote_id)" | Format-List *
   ```

5. Cuando esté COMPLETADO o COMPLETADO_CON_ERRORES, consultar detalles:

   ```powershell
   Invoke-RestMethod "http://localhost:8080/api/guias/pdf/lotes/$($lote.lote_id)/detalles?estado=ERROR"
   Invoke-RestMethod "http://localhost:8080/api/guias/pdf/lotes/$($lote.lote_id)/detalles?estado=SIN_PDF"
   ```

6. Para reintentar los pendientes ejecutar de nuevo `modo=PENDIENTES`. Para revisar de nuevo documentos ya descargados, `modo=VERIFICAR_TODOS`.

## Estados

- `NUEVA_VERSION`: se descargó, extrajo y guardó una versión nueva.
- `YA_PROCESADO`: ya había una versión en base de datos (solo modo PENDIENTES).
- `SIN_CAMBIOS`: hash igual al actual (modo VERIFICAR_TODOS).
- `VERSION_REUTILIZADA`: una versión previamente archivada vuelve a ser la actual.
- `SIN_PDF`: el Excel no aporta enlace PDF en la celda esperada.
- `ERROR`: descarga, extracción, tamaño máximo, validación o persistencia fallida.

## Precauciones

- **Ejecútalo solo una vez en tu ambiente de pruebas.** Los archivos PDF pueden ocupar varios gigabytes en conjunto; además se almacena su texto en JSONB. Comprueba el espacio disponible en PostgreSQL/Docker antes de iniciar.
- Cada PDF tiene un máximo configurado por `SEA_PDF_MAX_BYTES` (30 MiB por defecto). Algunos podrían superar el límite, y el lote seguirá registrando esos casos como `ERROR`.
- La descarga es secuencial para no saturar la web del SEA. Puede demorar considerablemente.
- No activa OCR ni embeddings; las páginas sin texto se registran para futura revisión.
- Si Spring Boot se detiene, al arrancar nuevamente el lote incompleto queda `INTERRUMPIDO` y puedes crear otro lote `PENDIENTES` para seguir. No se borran PDFs ya guardados.
- Los IDs de las hojas son fórmulas basadas en número de fila; para una tesis lista para producción hay que definir identidad documental estable antes de sincronizaciones con reordenaciones del Excel.
- Mantén estos endpoints restringidos a `localhost` durante desarrollo. Para publicar el sistema, agrega autenticación, autorización y protección contra abuso antes de habilitar operaciones POST administrativas.
- La revisión programada del Excel es independiente y **no lanza automáticamente descargas masivas de PDF**. La actualización del contenido almacenado exige un lote `VERIFICAR_TODOS` o lógica incremental adicional.

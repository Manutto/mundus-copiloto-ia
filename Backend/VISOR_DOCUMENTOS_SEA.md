# Visor documental SEA (solo lectura)

## Iniciar
1. Inicia PostgreSQL y luego ejecuta `PptestApplication` desde IntelliJ.
2. Abre `http://localhost:8080/visor.html` o pulsa **Abrir visor documental** desde `/`.
3. El visor obtiene los documentos desde `/api/guias?limite=500` y muestra estadísticas de `/api/guias/resumen`.
4. Selecciona una guía o criterio para ver la versión actual del PDF, pasar de página y consultar su JSON.
5. El botón **Descargar PDF guardado** recupera el archivo original desde PostgreSQL.

## Qué cambia
- Se agrega `src/main/resources/static/visor.html`.
- Se añade un enlace en `src/main/resources/static/index.html`.
- **No se modifican** controladores, servicios, base de datos, credenciales ni programación de sincronización.

## Endpoints existentes que utiliza
- `GET /api/guias?limite=500`
- `GET /api/guias/resumen`
- `GET /api/guias/{tipo}/{id}/pdf`
- `GET /api/guias/{tipo}/{id}/pdf/paginas?desde=N&limite=1`
- `GET /api/guias/{tipo}/{id}/pdf/original`

## Limitaciones
- Es un visor de diagnóstico, no una vista en tiempo real del PDF original; muestra texto extraído por PDFBox.
- No visualiza tablas, imágenes ni diseños del PDF. Para revisar esas partes utiliza el enlace al PDF guardado.
- Solo consulta la versión actual del PDF. El backend conserva las versiones anteriores mediante sus endpoints.
- No ofrece autenticación ni controles de permisos: utilízalo en desarrollo local, no lo expongas a Internet sin seguridad.

## Estado de actualización automática
- El índice Excel **ya** se revisa diariamente a las 04:00 de Chile mientras la aplicación está encendida (`sea.guias.cron`).
- Esta tarea actualiza metadatos del índice; **no** reprocesa automáticamente los PDF.
- Los lotes `PENDIENTES` y `VERIFICAR_TODOS` continúan siendo manuales.

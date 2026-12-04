# Módulo de ingesta del índice oficial del SEA — Mundus

## Alcance actual

- Mantiene los extractores PDF/PPT y la consulta espacial de proyectos SEIA existentes.
- Obtiene automáticamente la página oficial del SEA y busca el enlace XLSX actualizado.
- Lee las hojas **Guías** y **Criterios de Evaluación** con Apache POI, incluyendo los enlaces PDF escondidos en los hipervínculos del Excel.
- Guarda **un objeto JSON por guía o criterio** en `sea_documento.datos_json` (PostgreSQL `JSONB`).
- Utiliza PK compuesta `(tipo_documento, id_documento)`, ya que la numeración de las dos hojas es independiente.
- Detecta nuevos y modificados con hash SHA-256 de los campos del registro, **sin depender solamente de la fecha de resolución**.
- Registra una ejecución en `sea_sincronizacion` y conserva los documentos que desaparecen del índice como `presente_en_indice = false`.
- Ejecuta sincronización automática diariamente a las 04:00 hora de Santiago, sin obligar una descarga al iniciar Spring Boot.

**No** descarga todavía los PDF completos ni extrae su contenido para fragmentación. El JSON actual contiene **el catálogo y enlaces**, no el texto interior de las guías. No se implementa ningún LLM, embeddings ni RAG.

## 1. Requisitos

- Java 17+ (tu IntelliJ puede continuar utilizando Java 26).
- Docker Desktop con Docker Compose, o un PostgreSQL local configurado manualmente.
- Internet para sincronizar desde la página del SEA. También puedes probar la importación con el Excel local.

## 2. Levantar PostgreSQL

Desde la carpeta `pptest` que contiene `compose.yaml`:

```powershell
docker compose up -d
```

Se crea una base `mundus`, con usuario `mundus` y contraseña **solo para desarrollo local** `mundus_dev`, publicada únicamente en `127.0.0.1:5432`. La información se guarda en el volumen Docker `mundus_pgdata` aunque reinicies la aplicación.

Si ya tienes PostgreSQL en el puerto 5432, crea allí una base `mundus` y define variables de entorno:

```powershell
$env:DB_URL="jdbc:postgresql://localhost:5432/mundus"
$env:DB_USER="mundus"
$env:DB_PASSWORD="tu_password"
```

En IntelliJ puedes definir `DB_URL`, `DB_USER`, `DB_PASSWORD` en **Run > Edit Configurations > Environment variables**. La contraseña de `compose.yaml` es solo un ejemplo de desarrollo: no se debe usar en producción.

## 3. Ejecutar Spring Boot

Abre el proyecto como Maven en IntelliJ, espera la descarga de dependencias y ejecuta `PptestApplication`.

`src/main/resources/schema.sql` crea las tablas la primera vez y **no las borra** al reiniciar.

## 4. Sincronizar el Excel publicado por el SEA

```powershell
Invoke-RestMethod -Method Post -Uri "http://localhost:8080/api/guias/sincronizar"
```

El backend accede a `https://www.sea.gob.cl/guias-para-la-evaluacion-de-impacto-ambiental`, localiza el link `.xlsx`, lee los registros y ejecuta los UPSERT dentro de una transacción.

Ejemplo de respuesta esperada para el Excel de prueba (solo en una primera importación a una base vacía):

```json
{
  "estado": "OK",
  "total": 93,
  "nuevos": 93,
  "actualizados": 0,
  "sin_cambios": 0,
  "ausentes_del_indice": 0
}
```

Esta salida es ilustrativa: el archivo oficial y sus registros podrían cambiar.

### Alternativa sin internet: importar el Excel adjunto

```powershell
curl.exe -F "archivo=@C:\ruta\al\indice.xlsx" http://localhost:8080/api/guias/importar-excel
```

`importar-excel` es un endpoint de apoyo para pruebas; **no debe exponerse públicamente sin autenticación**.

## 5. Consultar lo guardado

- GET `http://localhost:8080/api/guias/resumen` — conteo por tipo y vigencia.
- GET `http://localhost:8080/api/guias?tipo=GUIA&limite=10` — primeras diez guías, incluyendo el JSON almacenado.
- GET `http://localhost:8080/api/guias?tipo=CRITERIO` — criterios.
- GET `http://localhost:8080/api/guias/GUIA/1` — guía con ID 1.
- GET `http://localhost:8080/api/guias/sincronizaciones` — historial de sincronización.
- POST `http://localhost:8080/api/guias/sincronizar` — actualizar desde el SEA.

Ejemplo para inspeccionar PostgreSQL directamente:

```powershell
docker exec -it mundus-postgres psql -U mundus -d mundus -c "SELECT tipo_documento, COUNT(*) FROM sea_documento GROUP BY tipo_documento;"
```

También puedes inspeccionar un campo JSONB:

```sql
SELECT id_documento, datos_json->>'nombre' AS nombre,
       datos_json->'enlaces'->>'documento_pdf' AS pdf
FROM sea_documento
WHERE tipo_documento = 'GUIA' AND id_documento = 1;
```

## 6. Configuración de la fuente

En `application.properties`:

```properties
sea.guias.url-pagina=${SEA_GUIAS_URL_PAGINA:https://www.sea.gob.cl/guias-para-la-evaluacion-de-impacto-ambiental}
sea.guias.url-excel=${SEA_GUIAS_URL_EXCEL:}
sea.guias.programacion-habilitada=${SEA_GUIAS_PROGRAMACION_HABILITADA:true}
sea.guias.cron=${SEA_GUIAS_CRON:0 0 4 * * *}
sea.guias.zona-horaria=America/Santiago
```

Si el SEA cambia el enlace al archivo Excel pero mantiene la página, la aplicación debería encontrarlo automáticamente. Si modifica toda la página, se puede fijar `SEA_GUIAS_URL_EXCEL` con una URL HTTPS en `sea.gob.cl` mientras se ajusta el localizador. El origen se limita al dominio oficial del SEA para reducir riesgos SSRF.

### Consideraciones

- La tarea programada corre **solo mientras el backend está activo**. Si el ordenador está apagado a las 04:00, no ejecutará la revisión de esa noche.
- Se limita a **una instancia** del backend. Al escalar a varias réplicas es necesario añadir un lock distribuido.
- No interpreta semánticamente las fechas escritas en el Excel: conserva las cadenas originales de `resolucion` y `extracto_diario_oficial`, además de año, vigencia y enlaces.
- Detectar cambios en el catálogo no garantiza detectar PDFs sustituidos en la misma URL sin actualizar el Excel: para esa garantía, más adelante debe agregarse descarga y comparación de hash de cada PDF.
- Se debe proteger los endpoints de escritura con autenticación antes de desplegarlo en un servidor accesible desde Internet.
- El historial no almacena versiones previas de cada registro; los conserva como estado actual. Se puede agregar versionado completo cuando se implemente la ingesta del contenido PDF.

## 7. Pruebas

`SeaCatalogoExcelTests` usa una copia del índice del SEA de 20/03/2026 (proporcionado para el desarrollo), con 65 guías y 28 criterios. Comprueba además que los enlaces embebidos se leen correctamente.

`PptestApplicationTests` arranca el contexto y **necesita PostgreSQL operativo**. Las otras pruebas del extractor SEA pueden ejecutarse de forma independiente si el servidor no está iniciado.

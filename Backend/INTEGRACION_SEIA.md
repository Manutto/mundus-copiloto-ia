# Integración SEA ArcGIS — proyectos ambientales

Se añadieron tres clases nuevas sin modificar `PptExtractorController.java`:

- `config/SeiaApiConfig.java`: configura el cliente HTTP con timeouts.
- `service/ProyectoSeiaService.java`: consulta las capas DIA (`2`) y EIA (`1`) del ArcGIS MapServer oficial.
- `controller/ProyectoSeiaController.java`: expone un endpoint propio con validaciones.

El formulario en `src/main/resources/static/index.html` incluye una sección adicional para probarlo.

## Cómo arrancar

Desde la raíz del proyecto, con Java 17+ y Maven instalados:

```bash
mvn spring-boot:run
```

En el navegador entra a `http://localhost:8080/` y utiliza la **opción 4**.
Si tu IDE gestiona Maven, puedes ejecutar `PptestApplication.java` directamente.

Para ejecutar las pruebas:

```bash
mvn test
```

**Nota:** el ZIP original incluye `mvnw` pero no trae el directorio `.mvn/wrapper` necesario para usar el wrapper de forma independiente; utiliza Maven instalado o el Maven integrado de tu IDE.

## Endpoint

```http
GET /api/proyectos/area?minLon=-70.75&minLat=-33.55&maxLon=-70.55&maxLat=-33.35&tipo=TODOS&limite=10
```

Parámetros:
- `minLon`, `maxLon`: longitud oeste/este, de -180 a 180.
- `minLat`, `maxLat`: latitud sur/norte, de -90 a 90.
- `tipo`: `TODOS` (predeterminado), `DIA` o `EIA`.
- `limite`: 1 a 100 por tipo (predeterminado 10). Por ejemplo, `TODOS` puede devolver hasta 20 proyectos.

Devuelve `area`, `total_obtenidos`, `capas` y `proyectos` (cada uno con `tipo`, `attributes` y `geometry`).
`geometry` se solicita en EPSG:4326: `x` = longitud y `y` = latitud.

```json
{
  "fuente": "https://arcgisv11.sea.gob.cl/server/rest/services/WEBServices/ProyectosSEIA/MapServer",
  "tipo_consulta": "DIA",
  "area": {"minLon": -70.75, "minLat": -33.55, "maxLon": -70.55, "maxLat": -33.35},
  "total_obtenidos": 1,
  "limite_por_tipo": 10,
  "capas": [{"tipo":"DIA","capa":2,"obtenidos":1,"puede_haber_mas":false}],
  "proyectos": [{"tipo":"DIA","attributes":{"NOMBRE_PROYECTO":"Ejemplo"},"geometry":{"x":-70.65,"y":-33.45}}]
}
```

El ejemplo de JSON es ilustrativo, no corresponde a proyectos reales.

## Consideraciones

- Esta consulta encuentra puntos geográficos dentro de un **rectángulo**, no proyectos por radio y no los polígonos reales de influencia ambiental.
- No se filtran estados de evaluación: salen los que devuelve SEA. No equivale a consultar solo RCA favorables.
- El límite es **por capa** y se indica `puede_haber_mas` cuando el resultado llega al límite o ArcGIS reporta recorte. No se implementó paginación todavía.
- El SEA puede modificar sus campos, capas o disponibilidad; por eso el servicio conserva los atributos originales y no depende de nombres de campos.
- HTTP 200 con `error` en el JSON de ArcGIS se convierte a HTTP 502 en nuestro endpoint.
- No se requieren nuevas dependencias: utiliza el cliente `RestClient` incluido con Spring WebMVC.
- Las pruebas unitarias simulan la respuesta del SEA; no realizan llamadas reales. Para una prueba real necesitas iniciar el backend con conexión de red.

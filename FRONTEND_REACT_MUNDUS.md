# Frontend React Mundus

La guía actual de instalación, Docker y pruebas está en [README.md](README.md).
El código de React está en `Frontend/` y el de Spring Boot en `Backend/`.

| Vista | Funciones |
| --- | --- |
| Resumen | Auditoría, cobertura y calidad de extracción |
| Biblioteca SEA | Títulos, búsqueda en texto, páginas, fragmentos, metadatos y versiones |
| Explorador de proyectos | Búsqueda por nombre, región y año, DIA/EIA; mapa opcional con Leaflet |
| Sincronizaciones | Historial y ejecución manual de ingesta y preparación |

La compilación de Vite genera `Frontend/dist/`. Docker la publica con Nginx.
El desarrollo continúa en http://localhost:5173/app/ y usa el backend del puerto
8080. No se agregaron modelos de lenguaje, embeddings ni OCR.

La API devuelve los metadatos bajo `documento`; React usa ese mismo nombre.
Las vistas secundarias se descargan al abrirlas. Las consultas sustituidas de
resumen, metadatos y búsqueda de contenido se cancelan para evitar resultados antiguos.

La base de Docker es independiente de una instalación previa. Las cantidades del
catálogo y la auditoría se muestran según los datos realmente cargados.

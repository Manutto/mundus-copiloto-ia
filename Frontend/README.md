# Frontend Mundus

React + TypeScript + Vite. Consulta `../README.md` para arrancar todo con Docker.

```powershell
npm.cmd ci
npm.cmd run dev
```

Abre http://localhost:5173/app/ con el backend en http://localhost:8080.
Las consultas `/api` pasan por el proxy de Vite.

```powershell
npm.cmd run typecheck
npm.cmd run build
npm.cmd run preview
```

La compilación queda en `dist/`. En Docker se sirve con Nginx en `/app/`.
Las vistas Biblioteca, Mapa, Sincronizaciones y Preparación de datos se cargan cuando se abren.

## Organización del código

```text
src/
  App.tsx                     Navegación y carga del resumen
  api.ts                      Fachada de acceso a la API
  components/
    Library.tsx               Búsqueda y selección de guías
    library/DocumentDetail    Lectura, metadatos, fragmentos y versiones
    GeoProjects.tsx           Filtros y búsqueda de proyectos
    projects/ProjectMap       Mapa Leaflet y selección de área
    projects/ProjectResultRow Fila y selección de un proyecto
    RcaPanel.tsx              Selección y resultados de lotes RCA
    rca/RcaExtractionDetail   Lectura de la extracción con evidencias
    DataPreparation.tsx      Operaciones de preparación documental
    preparation/PermitMatrix Matriz proyecto → PAS → guía
    preparation/StructuredPreview Texto y tablas por página
    overview/Overview        Indicadores y accesos rápidos
    Monitoring.tsx           Sincronizaciones e historial
  hooks/useRcaExtraction.ts   Peticiones, seguimiento y apertura de RCA
  services/http.ts            Peticiones HTTP y errores
  services/routes.ts          Construcción de rutas de consulta
  types/                      Contratos de datos por dominio
  constants/                  Parámetros de ejemplo del piloto
  utils/                      Fechas, números, enlaces y coordenadas
  styles.css                  Estilos compartidos
```

Las vistas componen componentes más pequeños. Las peticiones y el seguimiento de las RCA se
encapsulan en un hook; los contratos de datos se declaran en `types/`. Esta separación conserva
las rutas, los nombres de los campos JSON y el comportamiento de la interfaz.

## Formato y comprobaciones

El proyecto utiliza Prettier como herramienta de desarrollo: dos espacios de indentación,
comillas simples y líneas de referencia de 100 caracteres. Los bloques JSX, condiciones,
objetos y manejadores ocupan líneas separadas para facilitar su lectura.

```powershell
npm.cmd run format
npm.cmd run format:check
npm.cmd run typecheck
npm.cmd run build
```

Al añadir una vista, separa sus tipos, peticiones o componentes cuando tengan una responsabilidad
propia. Mantén la lógica de eventos fuera del JSX cuando su tamaño dificulte leer la pantalla.

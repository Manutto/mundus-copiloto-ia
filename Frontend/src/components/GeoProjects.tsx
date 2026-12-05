import { useCallback, useEffect, useRef, useState } from 'react';
import RcaPanel from './RcaPanel';
import {
  Crosshair,
  MapPinned,
  LocateFixed,
  Search,
  SlidersHorizontal,
  AlertTriangle,
  Layers,
  MousePointer2,
  RotateCcw,
  ChevronRight,
} from 'lucide-react';
import {
  api,
  fmt,
  routes,
  type Bounds,
  type Project,
  type ProjectResult,
  type ProjectFilters,
} from '../api';
import ProjectMap from './projects/ProjectMap';
import ProjectResultRow from './projects/ProjectResultRow';
import { CLINICA, SANTIAGO, valid } from '../utils/projectMap';

export default function GeoProjects() {
  const [bounds, setBounds] = useState<Bounds>(SANTIAGO);
  const [drawing, setDrawing] = useState(false);
  const [type, setType] = useState<'TODOS' | 'DIA' | 'EIA'>('TODOS');
  const [limit, setLimit] = useState(50);
  const [region, setRegion] = useState('');
  const [year, setYear] = useState('');
  const [name, setName] = useState('');
  const [restrictArea, setRestrictArea] = useState(false);
  const [filters, setFilters] = useState<ProjectFilters | null>(null);
  const [filterError, setFilterError] = useState('');
  const [data, setData] = useState<ProjectResult | null>(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');
  const [selected, setSelected] = useState<number | null>(null);
  const [rcaSelected, setRcaSelected] = useState<Record<string, Project>>({});
  const [manual, setManual] = useState(false);
  const [preparing, setPreparing] = useState(false);
  const [taskNote, setTaskNote] = useState('');
  const request = useRef<AbortController | null>(null);
  // Pide los filtros y cambia el estado solo cuando llega la respuesta (se puede llamar desde el efecto).
  const consultarFiltros = useCallback(
    (signal: AbortSignal) =>
      api<ProjectFilters>(routes.projectFilters, { signal }).then(setFilters, (e: unknown) => {
        if (!signal.aborted) setFilterError((e as Error).message);
      }),
    [],
  );
  const loadFilters = useCallback(
    (signal: AbortSignal) => {
      setFilterError('');
      return consultarFiltros(signal);
    },
    [consultarFiltros],
  );
  useEffect(() => {
    const controller = new AbortController();
    void consultarFiltros(controller.signal);
    return () => controller.abort();
  }, [consultarFiltros]);
  useEffect(() => () => request.current?.abort(), []);
  function changeFilters(change: () => void) {
    request.current?.abort();
    setLoading(false);
    setData(null);
    setSelected(null);
    setTaskNote('');
    setError('');
    change();
  }
  function changeBounds(b: Bounds) {
    changeFilters(() => {
      setBounds(b);
      setRestrictArea(true);
      setDrawing(false);
    });
  }
  const selectedProject = selected === null ? undefined : data?.proyectos[selected];
  const selectionArea =
    data?.area ??
    (selectedProject?.geometry
      ? {
          minLon: selectedProject.geometry.x - 0.005,
          maxLon: selectedProject.geometry.x + 0.005,
          minLat: selectedProject.geometry.y - 0.005,
          maxLat: selectedProject.geometry.y + 0.005,
        }
      : null);
  const canPrepare =
    !!selectionArea &&
    valid(selectionArea) &&
    selectionArea.maxLon - selectionArea.minLon <= 0.15 &&
    selectionArea.maxLat - selectionArea.minLat <= 0.15 &&
    !!selectedProject?.attributes.COMUNAS;
  async function prepareSelected() {
    const project = selectedProject;
    if (!project || !data || !selectionArea || !canPrepare) return;
    setPreparing(true);
    setError('');
    setTaskNote('');
    try {
      const job = await api<{ tarea_id: number }>('/api/datos/pilotos', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          ...selectionArea,
          comuna: String(project.attributes.COMUNAS || ''),
          expedientes: [String(project.attributes.ID_EXPEDIENTE)],
          maxDocumentos: 8,
          maxPaginas: 25,
          snifa: false,
        }),
      });
      setTaskNote(
        `Tarea #${job.tarea_id} creada. Revisa su progreso y resultados en Preparación de datos.`,
      );
    } catch (e) {
      setError((e as Error).message);
    } finally {
      setPreparing(false);
    }
  }
  const search = useCallback(async () => {
    if (restrictArea && !valid(bounds)) {
      setError('Las coordenadas no forman un rectángulo válido.');
      return;
    }
    request.current?.abort();
    const controller = new AbortController();
    request.current = controller;
    setLoading(true);
    setError('');
    setSelected(null);
    setTaskNote('');
    try {
      const result = await api<ProjectResult>(
        routes.projects(region, year, type, limit, restrictArea ? bounds : null, name),
        { signal: controller.signal },
      );
      if (!controller.signal.aborted) setData(result);
    } catch (e) {
      if (!controller.signal.aborted) {
        setData(null);
        setError(e instanceof Error ? e.message : 'No se pudo consultar el SEIA.');
      }
    } finally {
      if (!controller.signal.aborted) setLoading(false);
    }
  }, [bounds, type, limit, region, year, restrictArea, name]);
  const countDIA = data?.proyectos.filter((p) => p.tipo === 'DIA').length ?? 0;
  const countEIA = data?.proyectos.filter((p) => p.tipo === 'EIA').length ?? 0;
  const incomplete = data?.capas.some((c) => c.puede_haber_mas);
  const nameReviewLimit = data?.capas.some((c) => c.limite_revision_nombre);
  const resultRegion =
    filters?.regiones.find((r) => r.codigo === data?.filtros?.region)?.nombre ??
    data?.filtros?.region;
  const resultSummary = data
    ? [
        'Aprobados o en trámite',
        resultRegion ?? 'Todas las regiones',
        data.filtros?.anio ? `Presentados en ${data.filtros.anio}` : 'Todos los años',
        ...(data.filtros?.nombre ? [`Nombre: ${data.filtros.nombre}`] : []),
        ...(data.area ? ['Área del mapa'] : []),
      ].join(' · ')
    : 'Busca por región, año o nombre. Solo se incluyen proyectos aprobados o en trámite.';
  return (
    <div className="main-in geo-view">
      <div className="section-heading">
        <div>
          <div className="eyebrow">BUSCADOR DE PROYECTOS · SEA</div>
          <h2>Explorador de proyectos</h2>
          <p>
            Busca por región, año de presentación o nombre del proyecto. Puedes combinar los
            filtros.
          </p>
        </div>
        <div className="header-chip">
          <MapPinned size={16} /> Consulta nacional
        </div>
      </div>
      <div className="geo-layout">
        <aside className="panel geo-sidebar project-search-panel">
          <div className="geo-side-top">
            <span className="side-overline">FILTROS DE BÚSQUEDA</span>
            <h3>Buscar proyectos</h3>
            <p>No necesitas dibujar un área en el mapa.</p>
          </div>
          <form
            onSubmit={(e) => {
              e.preventDefault();
              void search();
            }}
          >
            <div className="geo-settings project-filters">
              <span className="form-label">Estado del proyecto</span>
              <p className="hint">
                <b>Solo aprobados o en trámite.</b> En el SEA, los proyectos en trámite figuran como
                «En Calificación».
              </p>
              <label className="form-label" htmlFor="project-name">
                Nombre del proyecto
              </label>
              <input
                id="project-name"
                className="project-name-input"
                type="search"
                maxLength={150}
                value={name}
                onChange={(e) => changeFilters(() => setName(e.target.value))}
                placeholder="Ej.: clínica Santa María"
              />
              <p className="hint">Nombre completo o palabras del nombre, con o sin tildes.</p>
              <label className="form-label" htmlFor="project-region">
                Región
              </label>
              <select
                id="project-region"
                disabled={!filters}
                value={region}
                onChange={(e) => changeFilters(() => setRegion(e.target.value))}
              >
                {filters ? (
                  <>
                    <option value="">Todas las regiones</option>
                    {filters.regiones.map((r) => (
                      <option key={r.codigo} value={r.codigo}>
                        {r.nombre}
                      </option>
                    ))}
                  </>
                ) : (
                  <option value="">Cargando regiones…</option>
                )}
              </select>
              <p className="hint">
                Región declarada por el SEA. Los proyectos interregionales tienen una opción propia.
              </p>
              <label className="form-label" htmlFor="project-year">
                Año de presentación
              </label>
              <select
                id="project-year"
                value={year}
                disabled={!filters}
                onChange={(e) => changeFilters(() => setYear(e.target.value))}
              >
                <option value="">Todos los años</option>
                {filters &&
                  Array.from(
                    { length: filters.anio_maximo - filters.anio_minimo + 1 },
                    (_, i) => filters.anio_maximo - i,
                  ).map((y) => (
                    <option key={y} value={y}>
                      {y}
                    </option>
                  ))}
              </select>
              <p className="hint">Corresponde a la fecha de presentación al SEIA.</p>
              {filterError && (
                <div className="inline-error" role="alert">
                  {filterError}
                  <button
                    type="button"
                    className="text-button"
                    onClick={() => void loadFilters(new AbortController().signal)}
                  >
                    Reintentar
                  </button>
                </div>
              )}
            </div>
            <div className="geo-settings">
              <label className="form-label">
                <SlidersHorizontal size={15} /> Tipo de evaluación
              </label>
              <div className="segment-radio">
                <button
                  type="button"
                  className={type === 'TODOS' ? 'selected' : ''}
                  onClick={() => changeFilters(() => setType('TODOS'))}
                >
                  Todos
                </button>
                <button
                  type="button"
                  className={type === 'DIA' ? 'selected' : ''}
                  onClick={() => changeFilters(() => setType('DIA'))}
                >
                  DIA
                </button>
                <button
                  type="button"
                  className={type === 'EIA' ? 'selected' : ''}
                  onClick={() => changeFilters(() => setType('EIA'))}
                >
                  EIA
                </button>
              </div>
              <label className="form-label" htmlFor="limit">
                Resultados por tipo
              </label>
              <select
                id="limit"
                value={limit}
                onChange={(e) => changeFilters(() => setLimit(Number(e.target.value)))}
              >
                <option value={10}>10 por tipo</option>
                <option value={25}>25 por tipo</option>
                <option value={50}>50 por tipo</option>
                <option value={100}>100 por tipo</option>
              </select>
            </div>
            <div className="geo-submit">
              <button
                type="submit"
                className="button primary wide"
                disabled={loading || drawing || !filters || (restrictArea && !valid(bounds))}
              >
                <Search size={17} />
                {loading ? 'Consultando SEA…' : 'Buscar proyectos'}
              </button>
              {error && (
                <div className="inline-error" role="alert">
                  <AlertTriangle size={15} />
                  {error}
                </div>
              )}
            </div>
          </form>
          <details
            className="map-tools"
            onToggle={(e) => {
              if (!e.currentTarget.open && restrictArea)
                changeFilters(() => {
                  setRestrictArea(false);
                  setDrawing(false);
                });
            }}
          >
            <summary>
              Filtrar por área (opcional)
              {restrictArea && <span className="tag neutral">Activo</span>}
            </summary>
            <div className="geo-settings">
              <label className="area-checkbox">
                <input
                  type="checkbox"
                  checked={restrictArea}
                  onChange={(e) =>
                    changeFilters(() => {
                      setRestrictArea(e.target.checked);
                      setDrawing(false);
                    })
                  }
                />{' '}
                Acotar al área del mapa
              </label>
              <p className="hint">
                La búsqueda solo usará el rectángulo cuando actives esta opción.
              </p>
            </div>
            <div className="geo-settings">
              <button
                type="button"
                className={`button ${drawing ? 'drawing' : ''} primary wide`}
                onClick={() => {
                  if (drawing) setDrawing(false);
                  else
                    changeFilters(() => {
                      setRestrictArea(true);
                      setDrawing(true);
                    });
                }}
              >
                <MousePointer2 size={17} />
                {drawing ? 'Cancelar selección' : 'Seleccionar área en el mapa'}
              </button>
              <div className="hint">
                {drawing
                  ? 'Haz clic en la primera esquina y luego en la esquina opuesta.'
                  : 'Dibuja el rectángulo seleccionando dos esquinas.'}
              </div>
              <button
                type="button"
                className="reset-link"
                onClick={() =>
                  changeFilters(() => {
                    setBounds(SANTIAGO);
                    setRegion('RM');
                    setYear('');
                    setName('');
                    setRestrictArea(true);
                    setDrawing(false);
                  })
                }
              >
                <RotateCcw size={14} /> Usar ejemplo Santiago
              </button>
              <button
                type="button"
                className="reset-link"
                onClick={() =>
                  changeFilters(() => {
                    setBounds(CLINICA);
                    setRegion('RM');
                    setRestrictArea(true);
                    setDrawing(false);
                  })
                }
              >
                Usar entorno de Clínica Santa María
              </button>
              <button type="button" className="coord-toggle" onClick={() => setManual((v) => !v)}>
                <Crosshair size={15} /> {manual ? 'Ocultar' : 'Editar'} coordenadas{' '}
                <ChevronRight size={15} />
              </button>
              {manual && (
                <div className="coord-grid">
                  {(Object.keys(bounds) as (keyof Bounds)[]).map((k) => (
                    <label key={k}>
                      {k}
                      <input
                        type="number"
                        step="0.000001"
                        value={bounds[k]}
                        onChange={(e) => changeBounds({ ...bounds, [k]: Number(e.target.value) })}
                      />
                    </label>
                  ))}
                </div>
              )}
            </div>
          </details>
          <div className="geo-explainer">
            <LocateFixed size={18} />
            <p>
              <b>Mapa de resultados</b> Muestra los puntos registrados por el SEA, no la zona real
              de influencia de cada proyecto.
            </p>
          </div>
        </aside>
        <section className="geo-main">
          <div className="map-card">
            <ProjectMap
              bounds={bounds}
              results={data?.proyectos ?? []}
              drawing={drawing}
              onBoundsChange={changeBounds}
              onDrawingChange={setDrawing}
              focusedProject={selected}
              restrictArea={restrictArea}
            />
            <div className="map-overlay">
              <span className="map-badge">
                <span className="status-dot" /> OpenStreetMap
              </span>
              <span className="map-area-badge">
                <Layers size={15} /> {restrictArea ? 'Área seleccionada' : 'Sin recorte por mapa'}
              </span>
            </div>
            <div className="legend">
              <span>
                <i className="legend-dot dia" />
                DIA
              </span>
              <span>
                <i className="legend-dot eia" />
                EIA
              </span>
              {restrictArea && (
                <span>
                  <i className="legend-line" />
                  Zona de búsqueda
                </span>
              )}
            </div>
          </div>
          {selected !== null && data && selectedProject?.tipo === 'DIA' && (
            <section className="panel prep-section">
              <h3>
                Preparar expediente{' '}
                {String(data.proyectos[selected]?.attributes.ID_EXPEDIENTE ?? '')}
              </h3>
              <p>
                Se indexarán sus documentos oficiales y se intentarán hasta 8 descargas, con páginas
                1–25 por PDF.{' '}
                {data.area
                  ? 'Se requiere un área menor de 0,15 grados por lado y comuna informada.'
                  : 'Se usará un entorno pequeño del punto del proyecto; se requiere ubicación y comuna informadas.'}
              </p>
              <button
                className="button secondary"
                disabled={preparing || !canPrepare}
                onClick={() => void prepareSelected()}
              >
                {preparing ? 'Creando tarea…' : 'Preparar este proyecto'}
              </button>
              {taskNote && <p role="status">{taskNote}</p>}
            </section>
          )}
          <RcaPanel
            projects={data?.proyectos ?? []}
            selected={rcaSelected}
            onSelected={setRcaSelected}
          />
          <div className="results-panel panel">
            <div className="results-title">
              <div>
                <h3>Proyectos encontrados</h3>
                <p>{resultSummary}</p>
              </div>
              {data && (
                <div className="result-counts">
                  <span className="pill dia">{fmt(countDIA)} DIA</span>
                  <span className="pill eia">{fmt(countEIA)} EIA</span>
                </div>
              )}
            </div>
            {incomplete && (
              <div className="notice-compact">
                <AlertTriangle size={15} />
                {nameReviewLimit
                  ? 'La búsqueda por nombre alcanzó el máximo de registros a revisar. Especifica más el nombre, la región o el año.'
                  : 'Se alcanzó el límite por tipo; pueden existir más proyectos. Ajusta la región, el año o el nombre.'}
              </div>
            )}
            {!data ? (
              <div className="map-empty">
                <MapPinned size={31} />
                <strong>{loading ? 'Buscando proyectos…' : 'Aún no hay resultados'}</strong>
                <span>La búsqueda consultará la API oficial ArcGIS del SEA.</span>
              </div>
            ) : data.proyectos.length ? (
              <div className="project-results">
                {data.proyectos.map((project, index) => (
                  <ProjectResultRow
                    key={`${project.tipo}-${project.attributes.OBJECTID ?? index}-${index}`}
                    project={project}
                    index={index}
                    selected={selected}
                    rcaSelected={rcaSelected}
                    onSelect={setSelected}
                    onRcaSelectionChange={setRcaSelected}
                  />
                ))}
              </div>
            ) : (
              <div className="map-empty">
                <Search size={27} />
                <strong>Sin coincidencias</strong>
                <span>Prueba con otra región, año o área del mapa.</span>
              </div>
            )}
          </div>
        </section>
      </div>
    </div>
  );
}

import { lazy, Suspense, useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  BookOpen,
  MapPinned,
  Activity,
  Layers,
  RefreshCw,
  Database,
  ChevronRight,
  ClipboardList,
} from 'lucide-react';
import { api, type Audit, type DocumentSummary, routes } from './api';
const Library = lazy(() => import('./components/Library'));
const GeoProjects = lazy(() => import('./components/GeoProjects'));
const Monitoring = lazy(() => import('./components/Monitoring'));
const DataPreparation = lazy(() => import('./components/DataPreparation'));
const MundusProyectos = lazy(() => import('./components/mundus/MundusProyectos'));

import Overview from './components/overview/Overview';
import type { View } from './types/navigation';

const nav = [
  { key: 'resumen', label: 'Resumen', Icon: Layers },
  { key: 'mundus', label: 'Proyectos Mundus', Icon: ClipboardList },
  { key: 'biblioteca', label: 'Biblioteca SEA', Icon: BookOpen },
  { key: 'mapa', label: 'Explorador de proyectos', Icon: MapPinned },
  { key: 'datos', label: 'Preparación de datos', Icon: Database },
  { key: 'actividad', label: 'Sincronizaciones', Icon: Activity },
] as const;

export default function App() {
  const [view, setView] = useState<View>('resumen');
  const [audit, setAudit] = useState<Audit | null>(null);
  const [docs, setDocs] = useState<DocumentSummary[]>([]);
  const [error, setError] = useState('');
  const [loading, setLoading] = useState(true);
  const [lastRefresh, setLastRefresh] = useState<Date | null>(null);
  const request = useRef<AbortController | null>(null);
  // Pide los datos y cambia el estado solo cuando llega la respuesta (se puede llamar desde el efecto).
  const consultar = useCallback(() => {
    request.current?.abort();
    const controller = new AbortController();
    request.current = controller;
    const options = { signal: controller.signal };
    return Promise.allSettled([
      api<Audit>(routes.audit, options),
      api<DocumentSummary[]>(routes.docs, options),
    ]).then(([a, d]) => {
      if (controller.signal.aborted) return;
      if (a.status === 'fulfilled') setAudit(a.value);
      if (d.status === 'fulfilled') setDocs(d.value);
      if (a.status === 'rejected' || d.status === 'rejected') {
        setError(
          [a, d]
            .filter((r) => r.status === 'rejected')
            .map((r) => (r as PromiseRejectedResult).reason?.message ?? 'Error al cargar datos')
            .join(' · '),
        );
      }
      setLastRefresh(new Date());
      setLoading(false);
    });
  }, []);
  const load = useCallback(() => {
    setLoading(true);
    setError('');
    return consultar();
  }, [consultar]);
  useEffect(() => {
    void consultar();
    return () => request.current?.abort();
  }, [consultar]);
  const name = useMemo(() => nav.find((i) => i.key === view)?.label ?? '', [view]);
  return (
    <div className="layout">
      <aside className="sidebar">
        <div className="brand">
          <div className="brand-symbol">
            <span>M</span>
          </div>
          <div>
            <strong>
              MUNDUS<span className="brand-dot">.</span>
            </strong>
            <small>INTELIGENCIA AMBIENTAL</small>
          </div>
        </div>
        <div className="sidebar-label">PLATAFORMA</div>
        <nav className="nav-list" aria-label="Navegación principal">
          {nav.map(({ key, label, Icon }) => (
            <button
              className={`nav-btn ${view === key ? 'active' : ''}`}
              key={key}
              title={label}
              aria-label={label}
              aria-current={view === key ? 'page' : undefined}
              onClick={() => setView(key)}
            >
              <Icon size={19} />
              <span>{label}</span>
              {view === key && <span className="active-indicator" />}
            </button>
          ))}
        </nav>
        <div className="sidebar-bottom">
          <div className="side-cap">
            <Database size={19} />
            <div>
              <strong>Datos oficiales SEA</strong>
              <span>PostgreSQL · JSONB</span>
            </div>
          </div>
          <div className="sidebar-footnote">
            Sistema de apoyo técnico
            <br />
            Sin LLM ni generación de respuestas
          </div>
        </div>
      </aside>
      <div className="right-side">
        <header className="topbar">
          <div className="breadcrumbs">
            Mundus IA <ChevronRight size={15} />
            <strong>{name}</strong>
          </div>
          <div className="top-right">
            <div className="live-data">
              <span className="status-dot" />
              {error ? 'Conexión parcial' : lastRefresh ? 'Datos del backend' : 'Conectando…'}
            </div>
            <button
              className="icon-action"
              title="Actualizar información"
              aria-label="Actualizar información"
              onClick={() => void load()}
              disabled={loading}
            >
              <RefreshCw className={loading ? 'spin' : ''} size={18} />
            </button>
            <span className="avatar">MI</span>
          </div>
        </header>
        <main className="main-scroll">
          <Suspense fallback={<div className="blank-state">Cargando vista…</div>}>
            {view === 'resumen' && (
              <Overview audit={audit} docs={docs} loading={loading} error={error} onGo={setView} />
            )}
            {view === 'biblioteca' && (
              <Library docs={docs} loading={loading} error={error} onRefresh={() => void load()} />
            )}
            {view === 'mapa' && <GeoProjects />}
            {view === 'actividad' && <Monitoring />}
            {view === 'datos' && <DataPreparation />}
            {view === 'mundus' && <MundusProyectos />}
          </Suspense>
        </main>
        <footer className="app-footer">
          <span>© Mundus IA · Entorno de desarrollo</span>
          <span>Fuente documental: Servicio de Evaluación Ambiental de Chile</span>
        </footer>
      </div>
    </div>
  );
}

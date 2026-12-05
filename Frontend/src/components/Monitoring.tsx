import { useEffect, useState } from 'react';
import {
  Activity,
  RefreshCw,
  CalendarClock,
  FileStack,
  AlertTriangle,
  CheckCircle2,
  ExternalLink,
  Database,
  ArrowRight,
} from 'lucide-react';
import { api, fmt, fmtDate, routes, type PdfBatch, type SyncRecord } from '../api';
export default function Monitoring() {
  const [sync, setSync] = useState<SyncRecord[]>([]);
  const [batches, setBatches] = useState<PdfBatch[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [running, setRunning] = useState('');
  const [success, setSuccess] = useState('');
  // Pide los historiales y cambia el estado solo cuando llega la respuesta.
  const consultar = () =>
    Promise.allSettled([api<SyncRecord[]>(routes.syncs), api<PdfBatch[]>(routes.batches)]).then(
      (res) => {
        if (res[0].status === 'fulfilled') setSync(res[0].value);
        if (res[1].status === 'fulfilled') setBatches(res[1].value);
        if (res.some((r) => r.status === 'rejected'))
          setError(
            'No se pudo obtener uno o ambos historiales. Comprueba que Spring Boot y PostgreSQL estén activos.',
          );
        setLoading(false);
      },
    );
  const load = () => {
    setLoading(true);
    setError('');
    return consultar();
  };
  useEffect(() => {
    void consultar();
  }, []);
  const action = async (name: string, url: string) => {
    if (
      !window.confirm(
        `¿Ejecutar ${name}?\n\nSolo debe utilizarse desde un entorno local confiable. No hay autenticación incorporada.`,
      )
    )
      return;
    setRunning(name);
    setError('');
    setSuccess('');
    try {
      const result = await api<Record<string, unknown>>(url, { method: 'POST' });
      setSuccess(
        `${name} iniciada. ${result.lote_id ? `Lote #${result.lote_id}.` : result.sincronizacion_id ? `Sincronización #${result.sincronizacion_id}.` : ''} Consulta el historial para ver su estado.`,
      );
      await load();
    } catch (e) {
      setError(e instanceof Error ? e.message : 'La operación falló.');
    } finally {
      setRunning('');
    }
  };
  return (
    <div className="main-in monitoring-view">
      <div className="section-heading">
        <div>
          <div className="eyebrow">INGESTA · ADMINISTRACIÓN LOCAL</div>
          <h2>Sincronizaciones</h2>
          <p>Historial de consultas al SEA, descargas y procesamiento documental.</p>
        </div>
        <button className="button secondary" disabled={loading} onClick={() => void load()}>
          <RefreshCw size={16} className={loading ? 'spin' : ''} /> Actualizar estado
        </button>
      </div>
      <div className="notice-compact security-note">
        <AlertTriangle size={17} />
        <span>
          Estos endpoints administrativos aún no cuentan con autenticación. No publiques Spring Boot
          en internet ni habilites acciones de escritura sin control de acceso.
        </span>
      </div>
      {error && (
        <div className="inline-error">
          <AlertTriangle size={18} />
          {error}
        </div>
      )}
      {success && (
        <div className="inline-success">
          <CheckCircle2 size={18} />
          {success}
        </div>
      )}
      <div className="schedule-grid">
        <div className="panel schedule-card">
          <CalendarClock size={23} />
          <small>Revisión del índice</small>
          <strong>Diaria · 04:00</strong>
          <span>Zona America/Santiago</span>
        </div>
        <div className="panel schedule-card">
          <FileStack size={23} />
          <small>Verificación de PDF</small>
          <strong>Domingos · 05:00</strong>
          <span>Comprueba cambios en los archivos</span>
        </div>
        <div className="panel schedule-card">
          <Database size={23} />
          <small>Preparación pendiente</small>
          <strong>Diaria · 06:30</strong>
          <span>Limpieza y fragmentación</span>
        </div>
      </div>
      <div className="admin-actions panel">
        <div className="panel-title">
          <div>
            <h3>Acciones manuales</h3>
            <p>
              Estas operaciones son opcionales; las tareas programadas necesitan Spring Boot en
              ejecución.
            </p>
          </div>
        </div>
        <div className="admin-buttons">
          <button
            className="button secondary"
            disabled={!!running}
            onClick={() => void action('Sincronización del Excel', '/api/guias/sincronizar')}
          >
            <RefreshCw size={16} /> Revisar Excel ahora
          </button>
          <button
            className="button secondary"
            disabled={!!running}
            onClick={() =>
              void action('Ingesta PDF pendiente', '/api/guias/pdf/lotes?modo=PENDIENTES')
            }
          >
            <FileStack size={16} /> PDF pendientes
          </button>
          <button
            className="button secondary"
            disabled={!!running}
            onClick={() => void action('Preparación documental', '/api/guias/preparacion/lotes')}
          >
            <Database size={16} /> Preparar versiones pendientes
          </button>
        </div>
        {running && <span className="working-label">Ejecutando: {running}…</span>}
      </div>
      <div className="monitor-grid">
        <section className="panel">
          <div className="panel-title">
            <div>
              <h3>Historial del índice Excel</h3>
              <p>Últimas sincronizaciones registradas en PostgreSQL.</p>
            </div>
            <Activity size={20} />
          </div>
          <div className="table-scroll">
            <table className="data-table">
              <thead>
                <tr>
                  <th>ID</th>
                  <th>Fecha</th>
                  <th>Estado</th>
                  <th>Registros</th>
                  <th>Nuevos</th>
                </tr>
              </thead>
              <tbody>
                {sync.map((r) => (
                  <tr key={r.id}>
                    <td>#{r.id}</td>
                    <td>{fmtDate(r.iniciada_en)}</td>
                    <td>
                      <span
                        className={`status-pill ${r.estado === 'OK' ? 'status-ready' : 'status-review'}`}
                      >
                        {r.estado}
                      </span>
                    </td>
                    <td>{fmt(r.total)}</td>
                    <td>{fmt(r.nuevos)}</td>
                  </tr>
                ))}
                {!sync.length && (
                  <tr>
                    <td colSpan={5} className="table-empty">
                      {loading ? 'Cargando…' : 'Sin registros disponibles.'}
                    </td>
                  </tr>
                )}
              </tbody>
            </table>
          </div>
        </section>
        <section className="panel">
          <div className="panel-title">
            <div>
              <h3>Lotes de descarga PDF</h3>
              <p>Procesos masivos recientes y posibles fallos.</p>
            </div>
            <FileStack size={20} />
          </div>
          <div className="table-scroll">
            <table className="data-table">
              <thead>
                <tr>
                  <th>Lote</th>
                  <th>Inicio</th>
                  <th>Estado</th>
                  <th>Avance</th>
                  <th>Errores</th>
                </tr>
              </thead>
              <tbody>
                {batches.map((r) => (
                  <tr key={r.lote_id}>
                    <td>#{r.lote_id}</td>
                    <td>{fmtDate(r.iniciado_en)}</td>
                    <td>
                      <span
                        className={`status-pill ${r.estado === 'COMPLETADO' ? 'status-ready' : 'status-review'}`}
                      >
                        {r.estado.replaceAll('_', ' ')}
                      </span>
                    </td>
                    <td>
                      {fmt(r.procesados)} / {fmt(r.total)}
                    </td>
                    <td>{fmt(r.errores)}</td>
                  </tr>
                ))}
                {!batches.length && (
                  <tr>
                    <td colSpan={5} className="table-empty">
                      {loading ? 'Cargando…' : 'Sin lotes registrados.'}
                    </td>
                  </tr>
                )}
              </tbody>
            </table>
          </div>
        </section>
      </div>
      <div className="monitor-foot">
        <span>
          <AlertTriangle size={16} /> Los horarios no se ejecutan si el backend está apagado; no hay
          recuperación de tareas perdidas.
        </span>
        <a
          href="https://www.sea.gob.cl/guias-para-la-evaluacion-de-impacto-ambiental"
          target="_blank"
          rel="noreferrer"
        >
          Ver catálogo oficial SEA <ExternalLink size={15} />
          <ArrowRight size={14} />
        </a>
      </div>
    </div>
  );
}

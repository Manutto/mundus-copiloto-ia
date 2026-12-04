import {
  BookOpen,
  MapPinned,
  FileText,
  ShieldAlert,
  Layers,
  RefreshCw,
  Database,
  ArrowUpRight,
  ChevronRight,
  CircleHelp,
} from 'lucide-react';
import { fmt, type Audit, type DocumentSummary } from '../../api';
import type { View } from '../../types/navigation';

function Banner({ text, kind = 'warning' }: { text: string; kind?: 'warning' | 'error' | 'note' }) {
  return (
    <div className={`banner ${kind}`} role="status">
      {kind === 'error' ? <ShieldAlert size={18} /> : <CircleHelp size={18} />}
      <span>{text}</span>
    </div>
  );
}

function Stat({
  name,
  value,
  sub,
  icon: Icon,
}: {
  name: string;
  value: string;
  sub: string;
  icon: typeof Database;
}) {
  return (
    <div className="stat-box">
      <div className="stat-top">
        <span>{name}</span>
        <Icon size={19} />
      </div>
      <strong>{value}</strong>
      <small>{sub}</small>
    </div>
  );
}

export default function Overview({
  audit,
  loading,
  error,
  onGo,
  docs,
}: {
  audit: Audit | null;
  loading: boolean;
  error: string;
  onGo: (v: View) => void;
  docs: DocumentSummary[];
}) {
  const q = audit?.totales_calidad;
  const ready = audit?.documentos_por_estado.find((s) => s.estado === 'LISTO')?.cantidad ?? 0;
  const review = audit?.documentos_por_estado.find((s) => s.estado === 'REVISAR')?.cantidad ?? 0;
  const percent = q?.paginas ? ((q.paginas - q.paginas_sin_texto) / q.paginas) * 100 : 0;
  const flagged = [...docs]
    .filter((d) => d.estado === 'REVISAR')
    .sort((a, b) => (b.paginas_sin_texto ?? 0) - (a.paginas_sin_texto ?? 0))
    .slice(0, 5);
  return (
    <div className="main-in">
      <div className="section-heading">
        <div>
          <div className="eyebrow">CENTRO DE INFORMACIÓN AMBIENTAL</div>
          <h2>Visión general</h2>
          <p>Estado de ingesta y calidad de los documentos oficiales del SEA.</p>
        </div>
        <button className="button secondary" onClick={() => onGo('biblioteca')}>
          Explorar biblioteca <ArrowUpRight size={16} />
        </button>
      </div>
      {error && <Banner kind="error" text={error} />}
      <div className="stats-grid">
        <Stat
          name="Documentos del catálogo"
          value={audit ? fmt(audit.documentos_indice) : loading ? '…' : '—'}
          sub="Guías y criterios del SEA"
          icon={BookOpen}
        />
        <Stat
          name="PDF preparados"
          value={audit ? `${fmt(audit.pdf_preparados)} / ${fmt(audit.pdf_actuales)}` : '—'}
          sub="Versiones actuales procesadas"
          icon={FileText}
        />
        <Stat
          name="Páginas procesadas"
          value={q ? fmt(q.paginas) : '—'}
          sub="Total acumulado en documentos"
          icon={Layers}
        />
        <Stat
          name="Fragmentos disponibles"
          value={q ? fmt(q.fragmentos) : '—'}
          sub="Sin embeddings ni LLM"
          icon={Database}
        />
      </div>
      <div className="overview-grid">
        <section className="panel coverage-panel">
          <div className="panel-title">
            <div>
              <h3>Calidad de la extracción</h3>
              <p>Las alertas requieren revisión humana; no equivalen a errores confirmados.</p>
            </div>
            <span className="tag neutral">Análisis automático</span>
          </div>
          <div className="coverage-figure">
            <div>
              <small>Páginas con texto extraíble</small>
              <strong>{q ? `${percent.toFixed(1).replace('.', ',')}%` : '—'}</strong>
            </div>
            <span>
              {q ? `${fmt(q.paginas - q.paginas_sin_texto)} de ${fmt(q.paginas)}` : 'Sin datos'}
            </span>
          </div>
          <div className="progress-track">
            <div style={{ width: `${percent}%` }} />
          </div>
          <div className="metrics-list">
            <div>
              <span className="marker amber" />
              <span>Páginas sin texto</span>
              <strong>{q ? fmt(q.paginas_sin_texto) : '—'}</strong>
            </div>
            <div>
              <span className="marker pale" />
              <span>Páginas con texto escaso</span>
              <strong>{q ? fmt(q.paginas_texto_escaso) : '—'}</strong>
            </div>
            <div>
              <span className="marker navy" />
              <span>Páginas con alertas</span>
              <strong>{q ? fmt(q.paginas_con_alertas) : '—'}</strong>
            </div>
          </div>
          <div className="subtle-callout">
            <ShieldAlert size={17} />
            <div>
              <b>{fmt(review)} documentos pendientes de revisión</b>
              <span>
                {fmt(ready)} documentos sin alertas según las reglas actuales. Las tablas, imágenes
                y mapas aún no han sido validados.
              </span>
            </div>
          </div>
        </section>
        <section className="panel tasks-panel">
          <div className="panel-title">
            <div>
              <h3>Accesos rápidos</h3>
              <p>Herramientas del módulo documental.</p>
            </div>
          </div>
          <button className="task-link" onClick={() => onGo('biblioteca')}>
            <span className="task-icon mint">
              <BookOpen size={20} />
            </span>
            <span>
              <b>Biblioteca documental</b>
              <small>Metadatos, PDF, texto y fragmentos</small>
            </span>
            <ChevronRight size={17} />
          </button>
          <button className="task-link" onClick={() => onGo('mapa')}>
            <span className="task-icon blue">
              <MapPinned size={20} />
            </span>
            <span>
              <b>Consultar proyectos SEIA</b>
              <small>DIA y EIA dentro de un área elegida</small>
            </span>
            <ChevronRight size={17} />
          </button>
          <button className="task-link" onClick={() => onGo('actividad')}>
            <span className="task-icon sand">
              <RefreshCw size={20} />
            </span>
            <span>
              <b>Historial de sincronización</b>
              <small>Revisiones del Excel y procesamiento de PDF</small>
            </span>
            <ChevronRight size={17} />
          </button>
          <div className="mini-note">
            <span className="status-dot" />
            Ingesta documental sin modelos de lenguaje
          </div>
        </section>
      </div>
      <section className="panel attention-panel">
        <div className="panel-title">
          <div>
            <h3>Documentos que requieren atención</h3>
            <p>Ordenados por cantidad de páginas sin texto extraíble.</p>
          </div>
          <button className="text-button" onClick={() => onGo('biblioteca')}>
            Ver todos <ChevronRight size={15} />
          </button>
        </div>
        {flagged.length ? (
          <div className="attention-items">
            {flagged.map((d) => (
              <button
                key={`${d.tipo_documento}-${d.id_documento}`}
                className="attention-item"
                onClick={() => {
                  sessionStorage.setItem(
                    'mundus-select-doc',
                    `${d.tipo_documento}/${d.id_documento}`,
                  );
                  onGo('biblioteca');
                }}
              >
                <span className="doc-square">
                  <FileText size={18} />
                </span>
                <span className="attention-title">
                  {d.nombre}
                  <small>
                    {d.tipo_documento === 'GUIA' ? 'Guía' : 'Criterio'} #{d.id_documento}
                  </small>
                </span>
                <span className="attention-count">{fmt(d.paginas_sin_texto)} páginas vacías</span>
                <ChevronRight size={16} />
              </button>
            ))}
          </div>
        ) : (
          <div className="empty-small">
            {loading ? 'Cargando documentos…' : 'No hay documentos con alertas para mostrar.'}
          </div>
        )}
      </section>
    </div>
  );
}

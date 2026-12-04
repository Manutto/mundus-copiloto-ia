import { ExternalLink } from 'lucide-react';
import { safeExternalUrl, type Project } from '../../api';

interface Props {
  project: Project;
  index: number;
  selected: number | null;
  rcaSelected: Record<string, Project>;
  onSelect: (index: number) => void;
  onRcaSelectionChange: (selection: Record<string, Project>) => void;
}

export default function ProjectResultRow({
  project: p,
  index: i,
  selected,
  rcaSelected,
  onSelect,
  onRcaSelectionChange,
}: Props) {
  const a = p.attributes || {};
  const url = safeExternalUrl(a.URL_EXPEDIENTE);
  const presented =
    typeof a.FECHA_PRESENTACION === 'number' ? new Date(a.FECHA_PRESENTACION) : null;
  const presentedDate =
    presented && !Number.isNaN(presented.getTime())
      ? presented.toLocaleDateString('es-CL', { timeZone: 'UTC' })
      : 'No informada';
  return (
    <div
      role="button"
      tabIndex={0}
      key={`${p.tipo}-${a.OBJECTID ?? i}-${i}`}
      className={`project-row ${selected === i ? 'chosen' : ''}`}
      onClick={() => onSelect(i)}
      onKeyDown={(e) => {
        if (e.key === 'Enter' || e.key === ' ') {
          e.preventDefault();
          onSelect(i);
        }
      }}
    >
      {p.tipo === 'EIA' && (
        <label
          className="rca-check"
          onClick={(e) => e.stopPropagation()}
          onKeyDown={(e) => e.stopPropagation()}
        >
          <input
            type="checkbox"
            aria-label={`Seleccionar EIA ${String(a.NOMBRE_PROYECTO)} para extraer RCA`}
            checked={!!rcaSelected[String(a.ID_EXPEDIENTE)]}
            disabled={
              !rcaSelected[String(a.ID_EXPEDIENTE)] && Object.keys(rcaSelected).length >= 100
            }
            onChange={(e) => {
              const next = { ...rcaSelected };
              if (e.target.checked) next[String(a.ID_EXPEDIENTE)] = p;
              else delete next[String(a.ID_EXPEDIENTE)];
              onRcaSelectionChange(next);
            }}
          />{' '}
          RCA
        </label>
      )}
      <span className={`result-type ${p.tipo === 'DIA' ? 'dia' : 'eia'}`}>{p.tipo}</span>
      <span className="project-title">
        <b>{String(a.NOMBRE_PROYECTO ?? 'Proyecto sin nombre')}</b>
        <small>
          {String(a.COMUNAS || a.REGION || 'Ubicación no indicada')} ·{' '}
          {String(a.ESTADO_EVALUACION || 'Sin estado')}
        </small>
        <small>Presentación: {presentedDate}</small>
      </span>
      {url && (
        <a
          className="project-outlink"
          href={url}
          target="_blank"
          rel="noreferrer"
          aria-label="Abrir expediente SEA"
          onClick={(e) => e.stopPropagation()}
        >
          <ExternalLink size={17} />
        </a>
      )}
    </div>
  );
}

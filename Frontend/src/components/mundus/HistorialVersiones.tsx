import { Eye, History } from 'lucide-react';
import { ETIQUETA_MOTIVO } from '../../constants/mundus';
import type { VersionResumen } from '../../types/mundus';
import { fmtDate } from '../../utils/format';

/** Historial de versiones del proyecto (D5): número, motivo, fecha, autor y "Ver" en solo lectura. */
export default function HistorialVersiones({
  versiones,
  viendo,
  onVer,
}: {
  versiones: VersionResumen[];
  viendo: number | null;
  onVer: (version: number) => void;
}) {
  const vigente = versiones.length ? versiones[versiones.length - 1].version : null;
  return (
    <section className="panel mundus-historial" aria-label="Historial de versiones">
      <div className="panel-title">
        <div>
          <h3>Historial de versiones</h3>
          <p>Cada guardado crea una versión nueva; las anteriores no se modifican.</p>
        </div>
        <History size={18} />
      </div>
      {!versiones.length && <div className="empty-small">Aún no hay versiones guardadas.</div>}
      <ol className="mundus-versiones">
        {[...versiones].reverse().map((v) => (
          <li key={v.version} className={viendo === v.version ? 'viendo' : ''}>
            <div>
              <strong>
                v{v.version}
                {v.version === vigente && <span className="status-pill status-ready">Vigente</span>}
              </strong>
              <span>{ETIQUETA_MOTIVO[v.motivoCambio] ?? v.motivoCambio}</span>
              <small>
                {fmtDate(v.creadoEn)} · {v.creadoPor}
              </small>
            </div>
            <button
              type="button"
              className="text-button"
              onClick={() => onVer(v.version)}
              aria-label={`Ver versión ${v.version}`}
            >
              <Eye size={14} /> Ver
            </button>
          </li>
        ))}
      </ol>
    </section>
  );
}

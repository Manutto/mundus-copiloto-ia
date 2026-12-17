import { useState } from 'react';
import { ChevronDown, ChevronRight, FileSearch } from 'lucide-react';
import type { SeccionGenerada } from '../../types/preinforme';
import {
  ETIQUETA_ESTADO,
  dividirParrafos,
  idCorto,
  segmentarPendientes,
} from '../../utils/preinforme';

/** Una sección del pre-informe: estado por color, texto con [PENDIENTE] destacado y evidencias (D4). */
export default function SeccionCard({ seccion }: { seccion: SeccionGenerada }) {
  const [verEvidencias, setVerEvidencias] = useState(false);
  const parrafos = dividirParrafos(seccion.texto);
  const evidenciasPorParrafo = new Map(seccion.evidencias.map((e) => [e.parrafo, e.fragmentoIds]));
  const totalFragmentos = seccion.evidencias.reduce((n, e) => n + e.fragmentoIds.length, 0);
  const m = seccion.metadatos;
  const clase = seccion.estado.toLowerCase();

  return (
    <article className={`pre-seccion estado-${clase}`} aria-label={`Sección ${seccion.codigo}`}>
      <header className="pre-seccion-head">
        <span className="pre-codigo">{seccion.codigo}</span>
        <h3>{seccion.titulo}</h3>
        <span className={`pre-badge estado-${clase}`}>{ETIQUETA_ESTADO[seccion.estado]}</span>
      </header>

      <div className="pre-texto">
        {parrafos.length === 0 && <p className="pre-vacio">Sin texto generado.</p>}
        {parrafos.map((parrafo, i) => {
          const ids = evidenciasPorParrafo.get(i + 1);
          return (
            <p key={i}>
              {segmentarPendientes(parrafo).map((s, j) =>
                s.pendiente ? (
                  <mark key={j} className="pre-pendiente">
                    {s.texto}
                  </mark>
                ) : (
                  <span key={j}>{s.texto}</span>
                ),
              )}
              {ids && ids.length > 0 && (
                <sup className="pre-ref" title={`${ids.length} fragmento(s) de respaldo`}>
                  [{i + 1}]
                </sup>
              )}
            </p>
          );
        })}
      </div>

      {seccion.faltantes.length > 0 && (
        <div className="pre-faltantes">
          <strong>Faltantes ({seccion.faltantes.length})</strong>
          <ul>
            {seccion.faltantes.map((f, i) => (
              <li key={i}>
                <span>{f.dato}</span>
                <small>
                  {f.motivo} · Responsable: {f.responsableSugerido}
                </small>
              </li>
            ))}
          </ul>
        </div>
      )}

      <button
        type="button"
        className="text-button pre-toggle"
        onClick={() => setVerEvidencias((v) => !v)}
        aria-expanded={verEvidencias}
      >
        {verEvidencias ? <ChevronDown size={14} /> : <ChevronRight size={14} />}
        <FileSearch size={14} /> Evidencias ({totalFragmentos})
      </button>
      {verEvidencias && (
        <div className="pre-evidencias">
          {totalFragmentos === 0 ? (
            <p className="pre-vacio">Esta sección no tiene fragmentos del RAG que la respalden.</p>
          ) : (
            seccion.evidencias.map((e) => (
              <div key={e.parrafo} className="pre-evidencia">
                <span>Párrafo {e.parrafo}</span>
                <div>
                  {e.fragmentoIds.map((id) => (
                    <code key={id} title={id}>
                      {idCorto(id)}
                    </code>
                  ))}
                </div>
              </div>
            ))
          )}
          {m.evidenciasDescartadas > 0 && (
            <p className="pre-descartadas">
              Guardrail: se descartaron {m.evidenciasDescartadas} evidencia(s) que no venían del
              RAG.
            </p>
          )}
        </div>
      )}

      <footer className="pre-meta">
        <span>{m.modelo}</span>
        {m.usoRespaldo && <span className="pre-respaldo">Respaldo local</span>}
        <span>
          {m.tokensEntrada.toLocaleString('es-CL')} → {m.tokensSalida.toLocaleString('es-CL')}{' '}
          tokens
        </span>
        <span>{(m.latenciaMs / 1000).toLocaleString('es-CL', { maximumFractionDigits: 1 })} s</span>
      </footer>
    </article>
  );
}

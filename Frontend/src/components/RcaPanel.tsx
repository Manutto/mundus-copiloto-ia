import type { Project } from '../api';
import { isRcaTaskActive as active, useRcaExtraction } from '../hooks/useRcaExtraction';
import RcaExtractionDetail from './rca/RcaExtractionDetail';

export default function RcaPanel({
  projects,
  selected,
  onSelected,
}: {
  projects: Project[];
  selected: Record<string, Project>;
  onSelected: (selection: Record<string, Project>) => void;
}) {
  const { task, job, error, starting, saved, detail, opening, start, open, close } =
    useRcaExtraction(selected);
  const count = Object.keys(selected).length;

  return (
    <section
      className="panel prep-section rca-panel"
      aria-label="Extracción de RCA de las EIA seleccionadas"
    >
      <h3>Extraer RCA de las EIA seleccionadas</h3>
      <p>
        Marca las EIA de los resultados. Se buscará su Resolución de Calificación Ambiental en el
        expediente oficial y se procesarán todas sus páginas, con OCR para los escaneos. Puedes
        conservar la selección entre búsquedas.
      </p>
      <div className="rca-actions">
        <button
          className="button secondary"
          disabled={!projects.some((p) => p.tipo === 'EIA')}
          onClick={() => {
            const next = { ...selected };
            for (const p of projects)
              if (p.tipo === 'EIA' && Object.keys(next).length < 100)
                next[String(p.attributes.ID_EXPEDIENTE)] = p;
            onSelected(next);
          }}
        >
          Seleccionar las EIA de estos resultados
        </button>
        <button className="text-button" disabled={!count} onClick={() => onSelected({})}>
          Limpiar selección
        </button>
      </div>
      <p>
        <b>{count} EIA seleccionadas</b> · Máximo 100 por lote. Los proyectos sin RCA y los fallos
        se mostrarán por separado.
      </p>
      {count > 0 && (
        <details>
          <summary>Ver selección</summary>
          <ul>
            {Object.entries(selected).map(([id, p]) => (
              <li key={id}>
                {String(p.attributes.NOMBRE_PROYECTO)}{' '}
                <button
                  className="text-button"
                  onClick={() => {
                    const next = { ...selected };
                    delete next[id];
                    onSelected(next);
                  }}
                >
                  Quitar
                </button>
              </li>
            ))}
          </ul>
        </details>
      )}
      <button
        className="button primary"
        onClick={() => void start()}
        disabled={!count || starting || !!(task && (!job || active(job.estado)))}
      >
        {starting ? 'Creando lote…' : 'Extraer descripción, impactos, PAS y región'}
      </button>
      {error && (
        <p className="inline-error" role="alert">
          {error}
        </p>
      )}
      {task && (
        <div className="rca-progress" role="status">
          <b>
            Lote #{task} · {job?.estado ?? 'Consultando…'}
          </b>
          <p>{job?.mensaje}</p>
          {job?.resultado && (
            <p>
              {job.resultado.procesados} de {job.resultado.seleccionados} EIA procesadas
            </p>
          )}
        </div>
      )}
      {job?.resultado?.proyectos.map((p) => (
        <div className="rca-item" key={p.expediente_id}>
          <b>{p.nombre ?? p.expediente_id}</b>
          <p>
            {p.estado.replaceAll('_', ' ')} {p.mensaje}
          </p>
          {p.resoluciones?.map((r, i) => (
            <div key={i}>
              {r.mensaje && <p className="inline-error">{r.mensaje}</p>}
              {r.extraccion_id && (
                <>
                  <p>
                    {r.cobertura?.paginas_procesadas}/{r.cobertura?.total_paginas_pdf} páginas ·{' '}
                    {r.cobertura?.paginas_ocr} con OCR · Revisión pendiente
                  </p>
                  {!!r.campos_sin_delimitar?.length && (
                    <p className="inline-error">
                      Texto conservado; apartados sin delimitar:{' '}
                      {r.campos_sin_delimitar
                        .map(
                          (f) =>
                            ({
                              descripcion_proyecto: 'descripción',
                              impactos: 'impactos',
                              pas: 'PAS',
                            })[f] ?? f,
                        )
                        .join(', ')}
                      . Revisa la RCA completa.
                    </p>
                  )}
                  <button
                    className="button secondary"
                    disabled={opening}
                    onClick={() => void open(r.extraccion_id!)}
                  >
                    Ver información extraída
                  </button>{' '}
                  <a href={`/api/datos/rca/extracciones/${r.extraccion_id}/exportar-json`} download>
                    Descargar JSON
                  </a>{' '}
                  ·{' '}
                  <a href={`/api/datos/rca/extracciones/${r.extraccion_id}/exportar-pdf`} download>
                    Descargar PDF simple
                  </a>
                </>
              )}
            </div>
          ))}
        </div>
      ))}
      {saved.length > 0 && (
        <details className="rca-history">
          <summary>RCA guardadas recientes ({saved.length})</summary>
          {saved.map((s) => (
            <div className="rca-item" key={s.id}>
              <b>{s.nombre}</b>
              <p>
                {s.cobertura.paginas_procesadas} páginas · {s.cobertura.paginas_ocr} con OCR ·
                Extracción #{s.id}
              </p>
              <button className="text-button" disabled={opening} onClick={() => void open(s.id)}>
                Ver extracción
              </button>{' '}
              ·{' '}
              <a href={`/api/datos/rca/extracciones/${s.id}/exportar-json`} download>
                JSON
              </a>{' '}
              ·{' '}
              <a href={`/api/datos/rca/extracciones/${s.id}/exportar-pdf`} download>
                PDF simple
              </a>
            </div>
          ))}
        </details>
      )}
      {detail && <RcaExtractionDetail detail={detail} onClose={close} />}
    </section>
  );
}

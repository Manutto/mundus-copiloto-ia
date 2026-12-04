import type { RcaExtraction } from '../../types/rca';

interface Props {
  detail: RcaExtraction;
  onClose: () => void;
}

export default function RcaExtractionDetail({ detail, onClose }: Props) {
  return (
    <div className="rca-detail">
      <div className="rca-actions">
        <h3>{detail.datos.nombre_proyecto}</h3>
        <button className="text-button" onClick={onClose}>
          Cerrar información
        </button>
      </div>
      <p>
        <b>Región:</b> {detail.datos.region.nombre} · Fuente: ficha oficial SEA
      </p>
      {detail.datos.menciones_region_rca && (
        <details>
          <summary>Referencias a regiones en el texto de la RCA</summary>
          <p>
            Estas citas permiten contrastar la ficha; una mención aislada no determina por sí sola
            la ubicación del proyecto.
          </p>
          {detail.datos.menciones_region_rca.map((r, i) => (
            <div className="rca-fragment" key={i}>
              <b>
                {r.nombre} · página {r.pagina_pdf}
              </b>
              <pre>{r.texto}</pre>
            </div>
          ))}
        </details>
      )}
      <p>{detail.datos.nota_extraccion}</p>
      <p>{detail.datos.nota_pas}</p>
      <p>
        <a
          href={`/api/datos/documentos/${detail.datos.original.documento_id}/original?version=${detail.datos.original.version_id}`}
          download
        >
          Descargar RCA original
        </a>{' '}
        ·{' '}
        <a href={`/api/datos/rca/extracciones/${detail.id}/exportar-json`} download>
          Descargar todo en JSON
        </a>{' '}
        ·{' '}
        <a href={`/api/datos/rca/extracciones/${detail.id}/exportar-pdf`} download>
          Descargar PDF simple
        </a>
      </p>
      {(
        [
          ['descripcion_proyecto', 'Descripción del proyecto'],
          ['impactos', 'Impactos, medidas y seguimiento'],
          ['pas', 'Permisos Ambientales Sectoriales (PAS)'],
        ] as const
      ).map(([key, label]) => (
        <details key={key}>
          <summary>{label}</summary>
          {detail.datos[key].secciones.length === 0 ? (
            <p>
              No se pudo delimitar este apartado automáticamente. Revisa el texto completo o el
              original.
            </p>
          ) : (
            detail.datos[key].secciones.map((s, i) => (
              <div key={i}>
                {s.fragmentos.map((f, j) => (
                  <div className="rca-fragment" key={j}>
                    <small>
                      Página {f.pagina_pdf} · {f.metodo}
                    </small>
                    <pre>{f.texto}</pre>
                  </div>
                ))}
              </div>
            ))
          )}
        </details>
      ))}
      <details>
        <summary>Menciones de artículos PAS ({detail.datos.menciones_pas.length})</summary>
        <p>
          Las menciones pueden incluir negaciones y referencias. Su estado de otorgamiento no está
          determinado.
        </p>
        {detail.datos.menciones_pas.map((m, i) => (
          <div className="rca-fragment" key={i}>
            <b>
              Artículo {m.articulo} · página {m.pagina_pdf}
            </b>
            <pre>{m.texto}</pre>
          </div>
        ))}
      </details>
      <details>
        <summary>
          Texto completo de la RCA ({detail.datos.cobertura.total_paginas_pdf} páginas)
        </summary>
        {detail.datos.paginas.map((p) => (
          <details key={p.pagina_pdf}>
            <summary>
              Página {p.pagina_pdf} · {p.metodo}
            </summary>
            {p.bloques.map((b) => (
              <pre key={b.id}>{b.texto}</pre>
            ))}
            {p.texto_nativo_original && (
              <details>
                <summary>Texto nativo original de la página</summary>
                <pre>{p.texto_nativo_original}</pre>
              </details>
            )}
          </details>
        ))}
      </details>
    </div>
  );
}

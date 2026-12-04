import type { StructuredDocument } from '../../types/preparation';

interface Props {
  structured: StructuredDocument;
  page: number;
  onPageChange: (page: number) => void;
}

export default function StructuredPreview({ structured, page, onPageChange }: Props) {
  const current = structured.paginas[page];
  return (
    <section className="panel prep-section">
      <h3>Texto, tablas y orden de lectura</h3>
      <p>
        {structured.cobertura_completa ? 'Todas las páginas extraídas' : 'Extracción parcial'} · PDF
        de {structured.total_paginas_pdf} páginas · sin validación humana
      </p>
      <label>
        Página PDF{' '}
        <select value={page} onChange={(e) => onPageChange(Number(e.target.value))}>
          {structured.paginas.map((p, i) => (
            <option key={p.pagina_pdf} value={i}>
              {p.pagina_pdf} · {p.metodo}
            </option>
          ))}
        </select>
      </label>
      <p>{current?.alertas.join(' · ')}</p>
      {current?.bloques.map((b) => (
        <div className="prep-block" key={b.id}>
          <small>
            {b.id} · {b.tipo} · {b.alertas.join(' · ')}
          </small>
          {b.filas ? (
            <div className="table-scroll">
              <table className="data-table">
                <tbody>
                  {b.filas.map((r, i) => (
                    <tr key={i}>
                      {r.map((c, j) => (
                        <td key={j}>{c}</td>
                      ))}
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          ) : (
            <pre>{b.texto}</pre>
          )}
        </div>
      ))}
      <details>
        <summary>Texto nativo original de la página</summary>
        <pre>{current?.texto_nativo_original || 'Sin texto nativo'}</pre>
      </details>
    </section>
  );
}

import { fmtDate, safeExternalUrl } from '../../api';
import type { PermitMatrixData } from '../../types/preparation';
import { DATA_API_BASE as base } from '../../constants/preparation';

interface Props {
  matrix: PermitMatrixData | null;
  matrixNote: string;
  selected: string;
}

export default function PermitMatrix({ matrix, matrixNote, selected }: Props) {
  return (
    <>
      <h3>Matriz proyecto → permiso → guía y requisitos</h3>
      {matrixNote && <p>{matrixNote}</p>}
      {matrix?.actualizacion_pendiente && (
        <div className="banner warning">
          Hay documentos, evidencias o guías nuevos desde esta matriz. Usa «Preparar / actualizar
          matrices de permisos» para incorporar los cambios.
        </div>
      )}
      {matrix && (
        <>
          <p>
            Preparada: {fmtDate(matrix.preparado_en)} · Interpretación técnica pendiente. Los
            indicios de presentación o pronunciamiento no acreditan otorgamiento sectorial.
          </p>
          <p>
            <a href={`${base}/proyectos/${selected}/matriz-permisos/exportar-json`}>
              Exportar matriz JSON con citas y apartados de guías
            </a>
          </p>
          {matrix.permisos.length === 0 && (
            <p>
              No hay menciones de PAS en el contenido procesado; faltan antecedentes para establecer
              los permisos del proyecto.
            </p>
          )}
          {matrix.permisos.map((r, i) => (
            <details className="prep-block" key={i}>
              <summary>
                PAS {r.articulo} · {r.reglamento_en_citas} · {r.evidencias.length} evidencias ·{' '}
                {r.guias_referencia.length} guías de referencia · {r.estado_permiso}
              </summary>
              <p>{r.pendientes.join(' · ')}</p>
              {r.evidencias.map((e) => (
                <details key={e.id}>
                  <summary>
                    {e.tipo_documento} · {e.pagina ? `página PDF ${e.pagina}` : 'HTML'} ·{' '}
                    {e.lectura_candidata}
                  </summary>
                  <blockquote>{e.cita}</blockquote>
                  <a href={safeExternalUrl(e.url)} target="_blank" rel="noreferrer">
                    {e.titulo}
                  </a>
                </details>
              ))}
              {r.guias_referencia.map((g) => (
                <div className="prep-block" key={g.guia_pas_id}>
                  <h4>{g.guia.nombre}</h4>
                  <p>
                    {g.guia.vigencia} según catálogo · Publicación {g.guia.anio_publicacion} ·{' '}
                    {g.compatibilidad_normativa}. Referencia técnica; no acredita que esta edición
                    se haya usado en el expediente.
                  </p>
                  <a href={safeExternalUrl(g.guia.url_pdf)} target="_blank" rel="noreferrer">
                    PDF oficial
                  </a>
                  {g.guia.secciones.map((s) => (
                    <details key={s.id}>
                      <summary>
                        {s.titulo} · páginas PDF {s.fragmentos.map((f) => f.pagina_pdf).join(', ')}
                      </summary>
                      {s.fragmentos.map((f, j) => (
                        <div key={j}>
                          <small>Página PDF {f.pagina_pdf}</small>
                          <pre>{f.texto}</pre>
                        </div>
                      ))}
                    </details>
                  ))}
                </div>
              ))}
            </details>
          ))}
        </>
      )}
    </>
  );
}

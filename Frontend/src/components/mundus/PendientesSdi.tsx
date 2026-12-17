import type { FilaSdi } from '../../services/mundus';

const grupos = [
  {
    origen: 'FORMULARIO',
    titulo: 'Pendientes del formulario',
    estilo: 'mundus-pendientes-formulario',
  },
  {
    origen: 'REVISION_DOCUMENTADA',
    titulo: 'Revisión con fuentes',
    estilo: 'mundus-pendientes-revision',
  },
  { origen: 'SUGERENCIA', titulo: 'Sugerencias por revisar', estilo: 'mundus-pendientes-revision' },
  {
    origen: 'ERROR_GENERACION',
    titulo: 'Secciones por regenerar',
    estilo: 'mundus-pendientes-error',
  },
  {
    origen: undefined,
    titulo: 'Pendientes sin origen registrado',
    estilo: 'mundus-pendientes-revision',
  },
] as const;

export default function PendientesSdi({ filas }: { filas: FilaSdi[] }) {
  if (filas.length === 0) return <p>No hay datos pendientes en la SDI.</p>;

  return grupos.map(({ origen, titulo, estilo }) => {
    const pendientes = filas.filter((fila) => fila.origen === origen);
    if (pendientes.length === 0) return null;
    return (
      <section className={`mundus-pendientes-grupo ${estilo}`} key={titulo}>
        <h4>
          {titulo} <span>{pendientes.length}</span>
        </h4>
        {pendientes.map((fila) => (
          <article key={`${fila.seccion}-${fila.dato}`}>
            <div className="mundus-seccion-pendiente">Sección {fila.seccion}</div>
            <h5>{fila.dato}</h5>
            <p>
              <strong>
                {origen === 'ERROR_GENERACION'
                  ? 'Acción siguiente'
                  : 'Decisión que depende del dato'}
              </strong>{' '}
              {fila.decision}
            </p>
            {fila.observacion && <p>{fila.observacion}</p>}
            {!!fila.fuentes?.length && (
              <ul>
                {fila.fuentes.map((fuente) => (
                  <li key={fuente.url}>
                    <a href={fuente.url} target="_blank" rel="noreferrer">
                      {fuente.titulo}
                    </a>
                  </li>
                ))}
              </ul>
            )}
            <dl>
              <div>
                <dt>{origen === 'SUGERENCIA' ? 'Responsable sugerido' : 'Responsable'}</dt>
                <dd>{fila.responsable || 'Por asignar'}</dd>
              </div>
              <div>
                <dt>Plazo</dt>
                <dd>{fila.plazo || 'Por acordar'}</dd>
              </div>
            </dl>
          </article>
        ))}
      </section>
    );
  });
}

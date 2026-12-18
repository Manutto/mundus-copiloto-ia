import { useState } from 'react';
import { ChevronDown, ChevronRight, Download, FileSpreadsheet, FileText } from 'lucide-react';
import type { Preinforme } from '../../services/mundus';
import { routes } from '../../services/routes';
import PendientesSdi from './PendientesSdi';

export default function ResultadosPreinforme({
  resultado,
  puedeGenerar,
  iniciando,
  guardando,
  onGenerar,
}: {
  resultado: Preinforme | null;
  puedeGenerar: boolean;
  iniciando: boolean;
  guardando: boolean;
  onGenerar: () => void;
}) {
  const [abierto, setAbierto] = useState<'word' | 'sdi' | null>(null);
  const completo = resultado?.estado === 'COMPLETO';
  const procesando = resultado !== null && !['COMPLETO', 'ERROR'].includes(resultado.estado);
  const seccionesFallidas = completo
    ? resultado.sdi.filter((fila) => fila.origen === 'ERROR_GENERACION').length
    : 0;
  const documentos = [
    { id: 'word', titulo: 'Preinforme', formato: 'Word', archivo: 'docx', Icono: FileText },
    {
      id: 'sdi',
      titulo: 'SDI de faltantes',
      formato: 'Excel',
      archivo: 'faltantes.xlsx',
      Icono: FileSpreadsheet,
    },
  ] as const;

  return (
    <section className="panel mundus-resultados" aria-labelledby="mundus-resultados-titulo">
      <div className="mundus-resultados-encabezado">
        <h3 id="mundus-resultados-titulo">Resultados del proyecto</h3>
        <button
          className="button primary"
          type="button"
          onClick={onGenerar}
          disabled={!puedeGenerar || iniciando || procesando || guardando}
        >
          {iniciando || procesando ? 'Generando…' : 'Generar preinforme'}
        </button>
      </div>
      {!puedeGenerar && (
        <p className="mundus-resultados-estado">
          Guarda la versión vigente para generar los documentos.
        </p>
      )}
      {puedeGenerar && !resultado && !iniciando && (
        <p className="mundus-resultados-estado">
          Genera el preinforme para ver y descargar los documentos.
        </p>
      )}
      {procesando && (
        <p className="mundus-resultados-estado" role="status">
          {resultado.seccionesListas} de {resultado.seccionesTotal} secciones procesadas.
        </p>
      )}
      {seccionesFallidas > 0 && (
        <p className="mundus-resultados-estado" role="alert">
          Preinforme con observaciones. Secciones por regenerar: {seccionesFallidas}.
        </p>
      )}
      {resultado?.estado === 'ERROR' && <p role="alert">Falló la generación del preinforme.</p>}
      {completo &&
        documentos.map(({ id, titulo, formato, archivo, Icono }) => {
          const expandido = completo && abierto === id;
          return (
            <section className="mundus-documento" key={id}>
              <div className="mundus-documento-barra">
                <button
                  id={`mundus-documento-${id}`}
                  className="mundus-documento-toggle"
                  type="button"
                  aria-controls={`mundus-vista-${id}`}
                  aria-expanded={expandido}
                  disabled={!completo}
                  onClick={() => setAbierto(expandido ? null : id)}
                >
                  {expandido ? <ChevronDown size={16} /> : <ChevronRight size={16} />}
                  <Icono size={20} />
                  <span>
                    <strong>{titulo}</strong>
                    <small>{formato}</small>
                  </span>
                </button>
                {completo && (
                  <a
                    className="button secondary mundus-documento-descarga"
                    href={`${routes.mundusPreinforme(resultado.id)}/${archivo}`}
                    aria-label={id === 'word' ? 'Descargar Word' : 'Descargar SDI'}
                  >
                    <Download size={16} /> Descargar
                  </a>
                )}
              </div>
              <div id={`mundus-vista-${id}`} hidden={!expandido}>
                {expandido && (
                  <div className="mundus-documento-contenido">
                    {id === 'word' ? (
                      resultado.secciones.map((seccion) => (
                        <article key={seccion.codigo}>
                          <h4>
                            {seccion.codigo} {seccion.titulo}
                          </h4>
                          <p>{seccion.texto}</p>
                        </article>
                      ))
                    ) : (
                      <PendientesSdi filas={resultado.sdi} />
                    )}
                  </div>
                )}
              </div>
            </section>
          );
        })}
    </section>
  );
}

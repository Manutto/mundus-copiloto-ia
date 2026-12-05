import { useCallback, useEffect, useState } from 'react';
import { AlertTriangle, FolderOpen, Plus, RefreshCw } from 'lucide-react';
import { mundusApi } from '../../services/mundus';
import type { ProyectoResumen } from '../../types/mundus';
import { fmtDate } from '../../utils/format';

/** Proyectos Mundus guardados, con su versión vigente. */
export default function ListaProyectos({
  onNuevo,
  onAbrir,
}: {
  onNuevo: () => void;
  onAbrir: (id: number) => void;
}) {
  const [proyectos, setProyectos] = useState<ProyectoResumen[]>([]);
  const [cargando, setCargando] = useState(true);
  const [error, setError] = useState('');
  // El estado cambia solo en los callbacks de la promesa, no dentro del efecto (react-hooks).
  const consultar = useCallback((signal?: AbortSignal) => {
    mundusApi
      .listar(signal)
      .then(setProyectos, (e: unknown) => {
        if (!signal?.aborted)
          setError(e instanceof Error ? e.message : 'Error al cargar proyectos');
      })
      .finally(() => {
        if (!signal?.aborted) setCargando(false);
      });
  }, []);
  const actualizar = () => {
    setCargando(true);
    setError('');
    consultar();
  };
  useEffect(() => {
    const controller = new AbortController();
    consultar(controller.signal);
    return () => controller.abort();
  }, [consultar]);
  return (
    <div className="main-in">
      <div className="section-heading">
        <div>
          <div className="eyebrow">MÓDULO I · ENTRADA SDI</div>
          <h2>Proyectos Mundus</h2>
          <p>Proyectos ingresados con los datos de la SDI, con todas sus versiones.</p>
        </div>
        <div className="mundus-acciones">
          <button className="button secondary" onClick={actualizar} disabled={cargando}>
            <RefreshCw size={16} className={cargando ? 'spin' : ''} /> Actualizar
          </button>
          <button className="button primary" onClick={onNuevo}>
            <Plus size={16} /> Nuevo proyecto
          </button>
        </div>
      </div>
      {error && (
        <div className="inline-error">
          <AlertTriangle size={17} />
          {error}
        </div>
      )}
      <section className="panel">
        <div className="table-scroll">
          <table className="data-table">
            <thead>
              <tr>
                <th>Nombre</th>
                <th>Tipo</th>
                <th>Regiones</th>
                <th>Versión vigente</th>
                <th>Última modificación</th>
                <th aria-label="Acciones" />
              </tr>
            </thead>
            <tbody>
              {!cargando && !proyectos.length && (
                <tr>
                  <td colSpan={6} className="table-empty">
                    Aún no hay proyectos. Crea el primero con «Nuevo proyecto».
                  </td>
                </tr>
              )}
              {proyectos.map((p) => (
                <tr key={p.proyectoId}>
                  <td className="mundus-nombre-celda">{p.nombre}</td>
                  <td>
                    <span className={`pill ${p.tipoIngreso.toLowerCase()}`}>{p.tipoIngreso}</span>
                  </td>
                  <td>{p.regiones.join(', ')}</td>
                  <td>v{p.versionActual}</td>
                  <td>{fmtDate(p.actualizadoEn)}</td>
                  <td>
                    <button className="text-button" onClick={() => onAbrir(p.proyectoId)}>
                      <FolderOpen size={14} /> Abrir
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </section>
    </div>
  );
}

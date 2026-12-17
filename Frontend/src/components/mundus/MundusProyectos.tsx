import { useEffect, useState } from 'react';
import { AlertTriangle } from 'lucide-react';
import { mundusApi } from '../../services/mundus';
import type { CatalogoRespuesta } from '../../types/mundus';
import FormularioSdi from './FormularioSdi';
import ListaProyectos from './ListaProyectos';
import PreinformeView from '../preinforme/PreinformeView';
import './mundus.css';

/** Vista "Proyectos Mundus": lista de proyectos, formulario SDI (B03) y pre-informe (B13). */
export default function MundusProyectos() {
  const [catalogo, setCatalogo] = useState<CatalogoRespuesta | null>(null);
  const [error, setError] = useState('');
  const [abierto, setAbierto] = useState<number | 'nuevo' | null>(null);
  const [preinforme, setPreinforme] = useState<{ id: number; nombre: string } | null>(null);
  useEffect(() => {
    const controller = new AbortController();
    mundusApi
      .catalogo(controller.signal)
      .then(setCatalogo)
      .catch((e: unknown) => {
        if (!controller.signal.aborted)
          setError(e instanceof Error ? e.message : 'No se pudo cargar el catálogo SDI');
      });
    return () => controller.abort();
  }, []);
  if (preinforme)
    return (
      <PreinformeView
        proyectoId={preinforme.id}
        nombreProyecto={preinforme.nombre}
        onVolver={() => {
          setAbierto(preinforme.id);
          setPreinforme(null);
        }}
      />
    );
  if (abierto === null)
    return <ListaProyectos onNuevo={() => setAbierto('nuevo')} onAbrir={setAbierto} />;
  if (error)
    return (
      <div className="main-in">
        <div className="inline-error">
          <AlertTriangle size={17} />
          {error}
        </div>
      </div>
    );
  if (!catalogo) return <div className="blank-state">Cargando catálogo SDI…</div>;
  return (
    <FormularioSdi
      catalogo={catalogo}
      proyectoInicial={abierto === 'nuevo' ? null : abierto}
      onVolver={() => setAbierto(null)}
      onPreinforme={(id, nombre) => setPreinforme({ id, nombre })}
    />
  );
}

import type { SeccionGenerada } from '../../types/preinforme';
import { compararCodigo } from '../../utils/preinforme';

/** Todos los faltantes del pre-informe, en el orden de las secciones (lo mismo que va al Excel). */
export default function TablaFaltantes({ secciones }: { secciones: SeccionGenerada[] }) {
  const filas = [...secciones]
    .sort((a, b) => compararCodigo(a.codigo, b.codigo))
    .flatMap((s) => s.faltantes.map((f) => ({ seccion: s, faltante: f })));

  if (filas.length === 0)
    return <div className="blank-state">El pre-informe no tiene faltantes.</div>;

  return (
    <div className="pre-tabla-wrap">
      <table className="pre-tabla">
        <thead>
          <tr>
            <th>Sección</th>
            <th>Dato faltante</th>
            <th>Motivo</th>
            <th>Decisión que depende</th>
            <th>Responsable</th>
          </tr>
        </thead>
        <tbody>
          {filas.map(({ seccion, faltante }, i) => (
            <tr key={i}>
              <td title={seccion.titulo}>{seccion.codigo}</td>
              <td>{faltante.dato}</td>
              <td>{faltante.motivo}</td>
              <td>{faltante.decisionDependiente}</td>
              <td>{faltante.responsableSugerido}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}

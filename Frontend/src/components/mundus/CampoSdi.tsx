import { AlertTriangle, FileText, Info, Link2 } from 'lucide-react';
import { ESTADOS, RESPONSABLE_POR_DEFECTO } from '../../constants/mundus';
import { esInyeccion } from '../../services/mundus';
import type { CampoCatalogo, ErrorCampo, EstadoCampo } from '../../types/mundus';
import type { CampoBorrador } from '../../utils/mundus';

export const MENSAJE_INYECCION = 'El texto contiene instrucciones no permitidas.';

/** Un campo de la SDI: valor según su tipo y estado DISPONIBLE, PENDIENTE o NO_APLICA. */
export default function CampoSdi({
  def,
  campo,
  errores,
  soloLectura,
  nota,
  onChange,
}: {
  def: CampoCatalogo;
  campo: CampoBorrador;
  errores: ErrorCampo[];
  soloLectura: boolean;
  /** Texto secundario propio del formulario (p. ej. un campo sincronizado con el encabezado). */
  nota?: string;
  onChange: (campo: CampoBorrador) => void;
}) {
  const id = `campo-${def.codigo}`;
  const cambiar = (parcial: Partial<CampoBorrador>) => onChange({ ...campo, ...parcial });
  const elegirEstado = (estado: EstadoCampo) => {
    if (estado === campo.estado) return cambiar({ estado: null }); // volver a "sin responder"
    cambiar({
      estado,
      responsable:
        estado === 'PENDIENTE' && !campo.responsable ? RESPONSABLE_POR_DEFECTO : campo.responsable,
    });
  };
  const largo = campo.valor.length;
  return (
    <div className={`mundus-campo ${errores.length ? 'con-error' : ''}`} id={id}>
      <div className="mundus-campo-head">
        <div>
          <label className="mundus-campo-label" htmlFor={`${id}-valor`}>
            {def.etiqueta}
            {def.obligatorio && (
              <span className="mundus-obligatorio" title="Obligatorio: no admite «No aplica»">
                *
              </span>
            )}
          </label>
          {def.seccionDdp && <span className="mundus-seccion">DdP {def.seccionDdp}</span>}
        </div>
        <div className="mundus-estado" role="radiogroup" aria-label={`Estado de ${def.etiqueta}`}>
          {ESTADOS.map((e) => {
            const bloqueado = e.valor === 'NO_APLICA' && def.obligatorio;
            return (
              <button
                key={e.valor}
                type="button"
                role="radio"
                aria-checked={campo.estado === e.valor}
                className={`estado-${e.valor.toLowerCase()} ${campo.estado === e.valor ? 'selected' : ''}`}
                disabled={soloLectura || bloqueado}
                title={bloqueado ? 'Campo obligatorio: usa «Pendiente» si aún no hay datos' : ''}
                onClick={() => elegirEstado(e.valor)}
              >
                {e.etiqueta}
              </button>
            );
          })}
        </div>
      </div>
      <p className="mundus-descripcion">{def.descripcion}</p>
      {def.ayuda && (
        <p className="mundus-ayuda">
          <Info size={13} /> <span>Observación de Mundus: {def.ayuda}</span>
        </p>
      )}

      {nota && (
        <p className="mundus-nota-campo">
          <Link2 size={13} /> {nota}
        </p>
      )}

      {campo.estado === 'DISPONIBLE' && (
        <div className="mundus-valor">
          {def.tipo === 'texto' && (
            <>
              <textarea
                id={`${id}-valor`}
                rows={3}
                value={campo.valor}
                maxLength={def.largoMax ?? 2000}
                readOnly={soloLectura}
                onChange={(e) => cambiar({ valor: e.target.value })}
              />
              {def.largoMin !== undefined && (
                <small className={largo < def.largoMin ? 'mundus-largo corto' : 'mundus-largo'}>
                  {largo} / {def.largoMin}–{def.largoMax ?? 2000} caracteres
                </small>
              )}
            </>
          )}
          {def.tipo === 'numero' && (
            <div className="mundus-con-unidad">
              <input
                id={`${id}-valor`}
                inputMode="decimal"
                placeholder="Ej. 85.000.000 o 1250,5"
                value={campo.valor}
                readOnly={soloLectura}
                onChange={(e) => cambiar({ valor: e.target.value })}
              />
              {def.unidad && <span>{def.unidad}</span>}
            </div>
          )}
          {def.tipo === 'fecha' && (
            <input
              id={`${id}-valor`}
              type="date"
              value={campo.valor}
              readOnly={soloLectura}
              onChange={(e) => cambiar({ valor: e.target.value })}
            />
          )}
          {def.tipo === 'archivo' && (
            <div className="mundus-con-unidad">
              <FileText size={15} />
              <input
                id={`${id}-valor`}
                placeholder="nombre-del-archivo.kmz"
                value={campo.valor}
                readOnly={soloLectura}
                onChange={(e) => cambiar({ valor: e.target.value })}
              />
            </div>
          )}
          {def.tipo === 'archivo' && (
            <small className="mundus-largo">Por ahora se registra el nombre del archivo.</small>
          )}
        </div>
      )}

      {campo.estado === 'PENDIENTE' && (
        <div className="mundus-pendiente">
          <label>
            <span>Responsable</span>
            <input
              value={campo.responsable}
              readOnly={soloLectura}
              onChange={(e) => cambiar({ responsable: e.target.value })}
            />
          </label>
          <label>
            <span>Fecha de entrega</span>
            <input
              type="date"
              value={campo.fechaEntrega}
              readOnly={soloLectura}
              onChange={(e) => cambiar({ fechaEntrega: e.target.value })}
            />
          </label>
        </div>
      )}

      {(campo.estado === 'PENDIENTE' || campo.estado === 'NO_APLICA') && (
        <label className="mundus-observacion">
          <span>Observación (opcional)</span>
          <input
            value={campo.observacion}
            readOnly={soloLectura}
            onChange={(e) => cambiar({ observacion: e.target.value })}
          />
        </label>
      )}

      {errores.map((e, i) => (
        <p className="mundus-error" key={i}>
          <AlertTriangle size={13} />
          {esInyeccion(e) ? `${MENSAJE_INYECCION} Revisa el texto y quítalas.` : e.mensaje}
        </p>
      ))}
    </div>
  );
}

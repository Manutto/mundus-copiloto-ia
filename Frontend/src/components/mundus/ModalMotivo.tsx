import { useEffect, useRef, useState } from 'react';
import { MOTIVOS_EDICION } from '../../constants/mundus';
import type { MotivoEdicion } from '../../types/mundus';

/** Pide uno de los 4 motivos de Mundus antes de guardar una versión nueva (PUT). */
export default function ModalMotivo({
  version,
  onConfirmar,
  onCancelar,
}: {
  version: number;
  onConfirmar: (motivo: MotivoEdicion) => void;
  onCancelar: () => void;
}) {
  const [motivo, setMotivo] = useState<MotivoEdicion | null>(null);
  const primero = useRef<HTMLInputElement>(null);
  useEffect(() => {
    primero.current?.focus();
    const cerrar = (e: KeyboardEvent) => e.key === 'Escape' && onCancelar();
    window.addEventListener('keydown', cerrar);
    return () => window.removeEventListener('keydown', cerrar);
  }, [onCancelar]);
  return (
    <div className="mundus-modal-fondo" onClick={onCancelar}>
      <div
        className="panel mundus-modal"
        role="dialog"
        aria-modal="true"
        aria-labelledby="mundus-modal-titulo"
        onClick={(e) => e.stopPropagation()}
      >
        <h3 id="mundus-modal-titulo">Guardar como versión {version}</h3>
        <p>Elige el motivo del cambio. Queda registrado en el historial y no se puede modificar.</p>
        <fieldset>
          <legend className="form-label">Motivo del cambio</legend>
          {MOTIVOS_EDICION.map((m, i) => (
            <label
              key={m.valor}
              className={`mundus-motivo ${motivo === m.valor ? 'selected' : ''}`}
            >
              <input
                ref={i === 0 ? primero : undefined}
                type="radio"
                name="motivo"
                value={m.valor}
                checked={motivo === m.valor}
                onChange={() => setMotivo(m.valor)}
              />
              <span>
                <strong>{m.etiqueta}</strong>
                <small>{m.ayuda}</small>
              </span>
            </label>
          ))}
        </fieldset>
        <div className="mundus-modal-acciones">
          <button type="button" className="button secondary" onClick={onCancelar}>
            Cancelar
          </button>
          <button
            type="button"
            className="button primary"
            disabled={!motivo}
            onClick={() => motivo && onConfirmar(motivo)}
          >
            Guardar versión {version}
          </button>
        </div>
      </div>
    </div>
  );
}

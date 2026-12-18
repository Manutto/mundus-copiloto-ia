import { useState } from 'react';
import { AlertTriangle, Plus, X } from 'lucide-react';
import { PAS_TITULOS } from '../../constants/mundus';
import { esInyeccion } from '../../services/mundus';
import type { ErrorCampo, RegionOficial } from '../../types/mundus';
import type { Borrador } from '../../utils/mundus';
import { MENSAJE_INYECCION } from './CampoSdi';

/** Errores del backend para un campo de la cabecera. */
function Errores({ errores, campo }: { errores: Map<string, ErrorCampo[]>; campo: string }) {
  return (
    <>
      {(errores.get(campo) ?? []).map((e, i) => (
        <p className="mundus-error" key={i}>
          <AlertTriangle size={13} />
          {esInyeccion(e) ? MENSAJE_INYECCION : e.mensaje}
        </p>
      ))}
    </>
  );
}

/** Datos generales del proyecto (cabecera de C2) y PAS activos. */
export default function EncabezadoProyecto({
  borrador,
  regiones,
  pasDisponibles,
  errores,
  soloLectura,
  onChange,
}: {
  borrador: Borrador;
  regiones: RegionOficial[];
  pasDisponibles: string[];
  errores: Map<string, ErrorCampo[]>;
  soloLectura: boolean;
  onChange: (parcial: Partial<Borrador>) => void;
}) {
  const [comuna, setComuna] = useState('');
  const alternar = (lista: string[], valor: string) =>
    lista.includes(valor) ? lista.filter((v) => v !== valor) : [...lista, valor];
  const agregarComuna = () => {
    const nueva = comuna.trim();
    if (nueva && !borrador.comunas.includes(nueva))
      onChange({ comunas: [...borrador.comunas, nueva] });
    setComuna('');
  };
  return (
    <section className="panel mundus-encabezado" aria-label="Datos generales del proyecto">
      <div className="mundus-grid">
        <label className="mundus-ancho" id="campo-nombre">
          <span className="form-label">Nombre del proyecto *</span>
          <input
            value={borrador.nombre}
            maxLength={300}
            readOnly={soloLectura}
            onChange={(e) => onChange({ nombre: e.target.value })}
          />
          <Errores errores={errores} campo="nombre" />
        </label>

        <div>
          <span className="form-label">Tipo de ingreso *</span>
          <div className="segment-radio mundus-segment">
            {(['DIA', 'EIA'] as const).map((t) => (
              <button
                key={t}
                type="button"
                className={borrador.tipoIngreso === t ? 'selected' : ''}
                disabled={soloLectura}
                onClick={() => onChange({ tipoIngreso: t })}
              >
                {t}
              </button>
            ))}
          </div>
        </div>

        <label id="campo-tipologia.literal">
          <span className="form-label">Tipología (literal art. 3) *</span>
          <input
            value={borrador.literal}
            placeholder="b"
            maxLength={10}
            readOnly={soloLectura}
            onChange={(e) => onChange({ literal: e.target.value })}
          />
          <Errores errores={errores} campo="tipologia.literal" />
        </label>

        <label className="mundus-ancho" id="campo-tipologia.descripcion">
          <span className="form-label">Descripción de la tipología</span>
          <input
            value={borrador.descripcionTipologia}
            placeholder="Líneas de transmisión eléctrica de alto voltaje y sus subestaciones"
            maxLength={500}
            readOnly={soloLectura}
            onChange={(e) => onChange({ descripcionTipologia: e.target.value })}
          />
          <Errores errores={errores} campo="tipologia.descripcion" />
        </label>

        <div className="mundus-ancho" id="campo-regiones">
          <label className="form-label" htmlFor="mundus-region">
            Regiones *
          </label>
          {!soloLectura && (
            <select
              id="mundus-region"
              value=""
              onChange={(e) => {
                if (e.target.value) onChange({ regiones: [...borrador.regiones, e.target.value] });
              }}
            >
              <option value="">Agregar región</option>
              {regiones
                .filter((r) => !borrador.regiones.includes(r.nombre))
                .map((r) => (
                  <option key={r.nombre} value={r.nombre}>
                    {r.nombre}
                  </option>
                ))}
            </select>
          )}
          <div className="mundus-chips">
            {borrador.regiones.map((region) => (
              <span className="mundus-chip selected" key={region}>
                {region}
                {!soloLectura && (
                  <button
                    type="button"
                    aria-label={`Quitar región ${region}`}
                    onClick={() =>
                      onChange({ regiones: borrador.regiones.filter((r) => r !== region) })
                    }
                  >
                    <X size={12} />
                  </button>
                )}
              </span>
            ))}
          </div>
          <Errores errores={errores} campo="regiones" />
        </div>

        <div className="mundus-ancho" id="campo-comunas">
          <span className="form-label">
            Comunas * <small>(donde se emplaza el proyecto)</small>
          </span>
          <div className="mundus-chips">
            {borrador.comunas.map((c) => (
              <span className="mundus-chip selected" key={c}>
                {c}
                {!soloLectura && (
                  <button
                    type="button"
                    aria-label={`Quitar ${c}`}
                    onClick={() => onChange({ comunas: borrador.comunas.filter((x) => x !== c) })}
                  >
                    <X size={12} />
                  </button>
                )}
              </span>
            ))}
            {!soloLectura && (
              <span className="mundus-chip-input">
                <input
                  value={comuna}
                  placeholder="Agregar comuna"
                  aria-label="Agregar comuna"
                  maxLength={100}
                  onChange={(e) => setComuna(e.target.value)}
                  onKeyDown={(e) => {
                    if (e.key === 'Enter') {
                      e.preventDefault();
                      agregarComuna();
                    }
                  }}
                />
                <button type="button" aria-label="Agregar comuna" onClick={agregarComuna}>
                  <Plus size={13} />
                </button>
              </span>
            )}
          </div>
          <Errores errores={errores} campo="comunas" />
        </div>

        <details
          className="mundus-ancho"
          id="campo-pasActivos"
          open={errores.has('pasActivos') || undefined}
        >
          <summary className="form-label">
            Permisos ambientales sectoriales (PAS)
            {borrador.pasActivos.length > 0 ? ` · ${borrador.pasActivos.length} seleccionados` : ''}
          </summary>
          <div className="mundus-chips">
            {pasDisponibles.map((pas) => (
              <label className="mundus-check" key={pas}>
                <input
                  type="checkbox"
                  checked={borrador.pasActivos.includes(pas)}
                  disabled={soloLectura}
                  onChange={() => onChange({ pasActivos: alternar(borrador.pasActivos, pas) })}
                />
                PAS {pas} · {PAS_TITULOS[pas] ?? ''}
              </label>
            ))}
          </div>
          <Errores errores={errores} campo="pasActivos" />
        </details>

        <label id="campo-creadoPor">
          <span className="form-label">Autor de la versión</span>
          <input
            value={borrador.creadoPor}
            placeholder="sin_usuario"
            maxLength={100}
            readOnly={soloLectura}
            onChange={(e) => onChange({ creadoPor: e.target.value })}
          />
          <Errores errores={errores} campo="creadoPor" />
        </label>
      </div>
    </section>
  );
}

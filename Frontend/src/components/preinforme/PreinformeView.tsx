import { useEffect, useMemo, useState } from 'react';
import {
  AlertTriangle,
  ArrowLeft,
  FileSpreadsheet,
  FileText,
  Loader2,
  RefreshCw,
  Sparkles,
} from 'lucide-react';
import { ErrorMundus, preinformeApi } from '../../services/mundus';
import type { EstadoSeccion, Preinforme } from '../../types/preinforme';
import { ETIQUETA_ESTADO, compararCodigo, porcentajeAvance, resumir } from '../../utils/preinforme';
import SeccionCard from './SeccionCard';
import TablaFaltantes from './TablaFaltantes';
import './preinforme.css';

export const INTERVALO_CONSULTA_MS = 2000;
const ESTADOS: EstadoSeccion[] = ['RESPALDADA', 'PARCIAL', 'SIN_INFORMACION'];

const clave = (proyectoId: number) => `mundus-preinforme-${proyectoId}`;

/** El último pre-informe se recuerda por navegador para volver a verlo; el almacenamiento puede fallar. */
function leerUltimo(proyectoId: number): number | null {
  try {
    const valor = Number(localStorage.getItem(clave(proyectoId)));
    return Number.isInteger(valor) && valor > 0 ? valor : null;
  } catch {
    return null;
  }
}

function recordar(proyectoId: number, id: number | null) {
  try {
    if (id === null) localStorage.removeItem(clave(proyectoId));
    else localStorage.setItem(clave(proyectoId), String(id));
  } catch {
    /* sin almacenamiento: solo se pierde el atajo */
  }
}

function mensaje(e: unknown, defecto: string) {
  return e instanceof Error && e.message ? e.message : defecto;
}

/** Vista del pre-informe (B13): generar, seguir el avance, revisar secciones y descargar Word y Excel. */
export default function PreinformeView({
  proyectoId,
  nombreProyecto,
  onVolver,
}: {
  proyectoId: number;
  nombreProyecto?: string;
  onVolver: () => void;
}) {
  const [idActual, setIdActual] = useState<number | null>(() => leerUltimo(proyectoId));
  const [preinforme, setPreinforme] = useState<Preinforme | null>(null);
  const [iniciando, setIniciando] = useState(false);
  const [error, setError] = useState('');
  const [filtro, setFiltro] = useState<EstadoSeccion | 'TODAS'>('TODAS');
  const [pestana, setPestana] = useState<'secciones' | 'faltantes'>('secciones');

  // Consulta el pre-informe cada 2 s mientras esté GENERANDO.
  useEffect(() => {
    if (idActual === null) return;
    const controller = new AbortController();
    let temporizador: ReturnType<typeof setTimeout> | undefined;
    const consultar = async () => {
      try {
        const p = await preinformeApi.obtener(idActual, controller.signal);
        if (controller.signal.aborted) return;
        setPreinforme(p);
        setError('');
        if (p.estado === 'GENERANDO') temporizador = setTimeout(consultar, INTERVALO_CONSULTA_MS);
      } catch (e) {
        if (controller.signal.aborted) return;
        if (e instanceof ErrorMundus && e.status === 404) {
          recordar(proyectoId, null);
          setIdActual(null);
          setPreinforme(null);
          return;
        }
        setError(mensaje(e, 'No se pudo consultar el pre-informe.'));
        temporizador = setTimeout(consultar, INTERVALO_CONSULTA_MS);
      }
    };
    void consultar();
    return () => {
      controller.abort();
      clearTimeout(temporizador);
    };
  }, [idActual, proyectoId]);

  async function generar() {
    setIniciando(true);
    setError('');
    try {
      const p = await preinformeApi.generar(proyectoId);
      recordar(proyectoId, p.id);
      setPreinforme(p);
      setFiltro('TODAS');
      setPestana('secciones');
      setIdActual(p.id);
    } catch (e) {
      setError(mensaje(e, 'No se pudo iniciar el pre-informe.'));
    } finally {
      setIniciando(false);
    }
  }

  const secciones = useMemo(
    () => [...(preinforme?.secciones ?? [])].sort((a, b) => compararCodigo(a.codigo, b.codigo)),
    [preinforme],
  );
  const resumen = useMemo(() => resumir(secciones), [secciones]);
  const visibles = filtro === 'TODAS' ? secciones : secciones.filter((s) => s.estado === filtro);
  const generando = preinforme?.estado === 'GENERANDO';
  const completo = preinforme?.estado === 'COMPLETO';
  const avance = preinforme ? porcentajeAvance(preinforme) : 0;

  return (
    <div className="main-in preinforme-vista">
      <div className="section-heading">
        <div>
          <button className="text-button" onClick={onVolver}>
            <ArrowLeft size={14} /> Volver al proyecto
          </button>
          <div className="eyebrow">PRE-INFORME · DESCRIPCIÓN DE PROYECTO</div>
          <h2>{nombreProyecto || `Proyecto ${proyectoId}`}</h2>
          <p>
            {preinforme
              ? `Pre-informe v${preinforme.version} · proyecto v${preinforme.proyectoVersion}` +
                (preinforme.versionAgente ? ` · agente ${preinforme.versionAgente}` : '')
              : 'Genera el borrador del Capítulo 1 a partir de la SDI vigente.'}
          </p>
        </div>
        <div className="mundus-acciones">
          {completo && (
            <>
              <a className="button secondary" href={preinformeApi.urlWord(preinforme.id)} download>
                <FileText size={16} /> Descargar Word
              </a>
              <a className="button secondary" href={preinformeApi.urlExcel(preinforme.id)} download>
                <FileSpreadsheet size={16} /> Descargar Excel
              </a>
            </>
          )}
          <button
            className="button primary"
            disabled={iniciando || generando}
            onClick={() => void generar()}
          >
            {iniciando || generando ? (
              <Loader2 size={16} className="pre-girando" />
            ) : preinforme ? (
              <RefreshCw size={16} />
            ) : (
              <Sparkles size={16} />
            )}
            {generando
              ? 'Generando…'
              : preinforme
                ? 'Generar nueva versión'
                : 'Generar pre-informe'}
          </button>
        </div>
      </div>

      {error && (
        <div className="inline-error" role="alert">
          <AlertTriangle size={17} />
          {error}
        </div>
      )}

      {!preinforme && !error && (
        <div className="blank-state">
          Aún no hay un pre-informe para este proyecto. Presiona “Generar pre-informe”.
        </div>
      )}

      {preinforme && (
        <>
          <section className="panel pre-avance" aria-label="Avance">
            <div className="pre-avance-head">
              <strong>
                {generando
                  ? 'Generando secciones…'
                  : completo
                    ? 'Pre-informe completo'
                    : 'La generación terminó con error'}
              </strong>
              <span>
                {preinforme.seccionesListas} de {preinforme.seccionesTotal} secciones · {avance} %
              </span>
            </div>
            <div
              className="progress-track"
              role="progressbar"
              aria-valuemin={0}
              aria-valuemax={100}
              aria-valuenow={avance}
            >
              <div style={{ width: `${avance}%` }} />
            </div>
            <div className="pre-resumen">
              {ESTADOS.map((e) => (
                <span key={e} className={`pre-badge estado-${e.toLowerCase()}`}>
                  {ETIQUETA_ESTADO[e]}: {resumen.porEstado[e]}
                </span>
              ))}
              <span className="pre-badge neutro">Faltantes: {resumen.faltantes}</span>
            </div>
          </section>

          <div className="pre-pestanas" role="tablist">
            <button
              role="tab"
              aria-selected={pestana === 'secciones'}
              className={pestana === 'secciones' ? 'activa' : ''}
              onClick={() => setPestana('secciones')}
            >
              Secciones ({secciones.length})
            </button>
            <button
              role="tab"
              aria-selected={pestana === 'faltantes'}
              className={pestana === 'faltantes' ? 'activa' : ''}
              onClick={() => setPestana('faltantes')}
            >
              Faltantes ({resumen.faltantes})
            </button>
            {pestana === 'secciones' && (
              <select
                aria-label="Filtrar por estado"
                value={filtro}
                onChange={(e) => setFiltro(e.target.value as EstadoSeccion | 'TODAS')}
              >
                <option value="TODAS">Todos los estados</option>
                {ESTADOS.map((e) => (
                  <option key={e} value={e}>
                    {ETIQUETA_ESTADO[e]}
                  </option>
                ))}
              </select>
            )}
          </div>

          {pestana === 'secciones' ? (
            <div className="pre-secciones">
              {visibles.map((s) => (
                <SeccionCard key={s.codigo} seccion={s} />
              ))}
              {visibles.length === 0 && (
                <div className="blank-state">
                  {generando
                    ? 'Esperando las primeras secciones…'
                    : 'No hay secciones con ese estado.'}
                </div>
              )}
            </div>
          ) : (
            <TablaFaltantes secciones={secciones} />
          )}

          {secciones.length > 0 && (
            <footer className="pre-pie" aria-label="Métricas de la generación">
              <span>Modelo: {resumen.modelos.join(', ') || '—'}</span>
              <span>
                Respaldo local: {resumen.seccionesConRespaldo} de {secciones.length} secciones
              </span>
              <span>
                Tokens: {resumen.tokensEntrada.toLocaleString('es-CL')} entrada ·{' '}
                {resumen.tokensSalida.toLocaleString('es-CL')} salida
              </span>
              <span>
                Latencia promedio por sección:{' '}
                {(resumen.latenciaPromedioMs / 1000).toLocaleString('es-CL', {
                  maximumFractionDigits: 1,
                })}{' '}
                s
              </span>
            </footer>
          )}
        </>
      )}
    </div>
  );
}

import { useCallback, useEffect, useState } from 'react';
import { api, fmt, fmtDate, safeExternalUrl } from '../api';

import type {
  PreparedProject,
  SourceDocument,
  PermitEvidence,
  PreparationTask,
  PreparationSummary,
  StructuredDocument,
  PermitMatrixData,
} from '../types/preparation';

import { DATA_API_BASE as base, PROVIDENCIA_PILOT as pilot } from '../constants/preparation';
import PermitMatrix from './preparation/PermitMatrix';
import StructuredPreview from './preparation/StructuredPreview';

const active = (t: PreparationTask) => ['EN_COLA', 'EN_PROCESO'].includes(t.estado);

export default function DataPreparation() {
  const [summary, setSummary] = useState<Record<string, number>>({});
  const [projects, setProjects] = useState<PreparedProject[]>([]);
  const [tasks, setTasks] = useState<PreparationTask[]>([]);
  const [preps, setPreps] = useState<PreparationSummary[]>([]);
  const [error, setError] = useState('');
  const [sending, setSending] = useState(false);
  const [revision, setRevision] = useState(0);
  const [selected, setSelected] = useState('');
  const [detail, setDetail] = useState<{
    documentos: SourceDocument[];
    evidencias_pas: PermitEvidence[];
  } | null>(null);
  const [from, setFrom] = useState(1);
  const [to, setTo] = useState(25);
  const [guia, setGuia] = useState(26);
  const [structured, setStructured] = useState<StructuredDocument | null>(null);
  const [page, setPage] = useState(0);
  const [source, setSource] = useState('TODAS');
  const [matrix, setMatrix] = useState<PermitMatrixData | null>(null);
  const [matrixNote, setMatrixNote] = useState('');
  const running = tasks.some(active);
  const refresh = useCallback(() => setRevision((x) => x + 1), []);
  // Al cambiar el proyecto elegido o al refrescar, se limpian el detalle y la matriz durante el
  // render (patrón de React para ajustar el estado cuando cambia un valor), no dentro del efecto.
  const vista = `${selected}|${revision}`;
  const [vistaPrevia, setVistaPrevia] = useState(vista);
  if (vista !== vistaPrevia) {
    setVistaPrevia(vista);
    setDetail(null);
    setMatrix(null);
    setMatrixNote('');
  }
  useEffect(() => {
    const controller = new AbortController();
    const options = { signal: controller.signal };
    void Promise.all([
      api<Record<string, number>>(base + '/resumen', options),
      api<PreparedProject[]>(base + '/proyectos', options),
      api<PreparationTask[]>(base + '/tareas', options),
      api<PreparationSummary[]>(base + '/preparaciones', options),
    ])
      .then(([s, p, t, r]) => {
        setSummary(s);
        setProjects(p);
        setTasks(t);
        setPreps(r);
        setError('');
      })
      .catch((e) => {
        if (!controller.signal.aborted) setError(e.message);
      });
    return () => controller.abort();
  }, [revision]);
  useEffect(() => {
    if (!running) return;
    const timer = setInterval(refresh, 3000);
    return () => clearInterval(timer);
  }, [running, refresh]);
  useEffect(() => {
    if (!selected) return;
    const c = new AbortController();
    void api<{ documentos: SourceDocument[]; evidencias_pas: PermitEvidence[] }>(
      base + '/proyectos/' + selected,
      {
        signal: c.signal,
      },
    )
      .then(setDetail)
      .catch((e) => {
        if (!c.signal.aborted) setError(e.message);
      });
    return () => c.abort();
  }, [selected, revision]);
  useEffect(() => {
    if (!selected) return;
    const c = new AbortController();
    void api<PermitMatrixData>(`${base}/proyectos/${selected}/matriz-permisos`, {
      signal: c.signal,
    })
      .then(setMatrix)
      .catch((e) => {
        if (!c.signal.aborted)
          setMatrixNote(e.status === 404 ? 'La matriz aún no se ha preparado.' : e.message);
      });
    return () => c.abort();
  }, [selected, revision]);
  async function submit(url: string, body?: unknown) {
    setSending(true);
    setError('');
    try {
      await api(url, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        ...(body ? { body: JSON.stringify(body) } : {}),
      });
      refresh();
    } catch (e) {
      setError((e as Error).message);
    } finally {
      setSending(false);
    }
  }
  async function viewPrep(id: number) {
    setSending(true);
    try {
      setStructured(await api<StructuredDocument>(`${base}/preparaciones/${id}`));
      setPage(0);
    } catch (e) {
      setError((e as Error).message);
    } finally {
      setSending(false);
    }
  }
  return (
    <div className="main-in data-preparation">
      <div className="section-heading">
        <div>
          <div className="eyebrow">FUENTES, ESTRUCTURA Y EVIDENCIA</div>
          <h2>Preparación de datos</h2>
          <p>
            Originales versionados, extracción local y cobertura explícita. Sin LLM ni embeddings.
          </p>
        </div>
        <button className="button secondary" onClick={refresh}>
          Actualizar
        </button>
      </div>
      {error && (
        <div className="banner error" role="alert">
          {error}
        </div>
      )}
      <div className="banner warning">
        Pendiente de validación humana. Una mención a un PAS no acredita que se haya otorgado ni que
        aplique al proyecto. El piloto no representa expedientes completos.
      </div>
      <section className="panel prep-section">
        <h3>Qué datos tenemos y cómo se conectan</h3>
        <p>
          La biblioteca conserva las guías como PDF y JSON. Cada proyecto tiene su ficha y una parte
          de sus documentos. La matriz conecta las evidencias de permisos con las guías PAS y sus
          capítulos literales de aplicabilidad, requisitos y tramitación.
        </p>
        <p>
          Las referencias del catálogo actual pueden ser posteriores al proyecto histórico. El
          estado del proyecto y el de cada permiso se revisan por separado. Las condiciones y
          recomendaciones de las guías se conservan para revisión técnica.
        </p>
        <button
          className="button secondary"
          disabled={sending || running}
          onClick={() => void submit(base + '/matrices/preparar')}
        >
          Preparar / actualizar matrices de permisos
        </button>
      </section>
      <div className="stats-grid">
        {[
          ['proyectos', 'Proyectos'],
          ['documentos', 'Enlaces indexados'],
          ['descargados', 'Documentos descargados'],
          ['menciones_pas', 'Menciones a PAS'],
        ].map(([k, title]) => (
          <div className="stat-box" key={k}>
            <span>{title}</span>
            <strong>{fmt(summary[k])}</strong>
          </div>
        ))}
      </div>
      <section className="panel prep-section">
        <h3>Piloto: entorno de Clínica Santa María, Providencia</h3>
        <p>
          Seis expedientes independientes: ampliación de la clínica, Providencia 435, Santa María
          120, TVN, Neurocirugía y Hospital del Salvador. Incluye estados desistido y aprobado. Área
          aproximada de 2 × 2 km; los puntos del SEA requieren contraste con la ubicación efectiva.
        </p>
        <p>
          Por ejecución: hasta 8 documentos por proyecto y páginas 1–25 de cada PDF. Se priorizan
          PAS, RCA, ICE y antecedentes ambientales. Los demás enlaces quedan pendientes. SNIFA se
          incorpora con relación al expediente por verificar.
        </p>
        <div className="prep-actions">
          <button
            className="button primary"
            disabled={sending || running}
            onClick={() => void submit(base + '/pilotos', pilot)}
          >
            {running
              ? 'Preparación en curso…'
              : projects.length
                ? 'Revisar fuentes y continuar piloto'
                : 'Iniciar piloto de seis proyectos'}
          </button>
          <button
            className="button secondary"
            disabled={sending || running}
            onClick={() => void submit(base + '/formatos/revisar')}
          >
            Revisar formatos descargados
          </button>
        </div>
      </section>
      <section className="panel prep-section">
        <h3>Expedientes incorporados</h3>
        <div className="table-scroll">
          <table className="data-table">
            <thead>
              <tr>
                <th>Proyecto</th>
                <th>Estado SEA</th>
                <th>Enlaces / pendientes</th>
                <th>Menciones PAS</th>
                <th>Acciones</th>
              </tr>
            </thead>
            <tbody>
              {projects.map((p) => (
                <tr key={p.expediente_id}>
                  <td className="prep-title">
                    <button className="text-button" onClick={() => setSelected(p.expediente_id)}>
                      {p.nombre}
                    </button>
                    <small>Expediente {p.expediente_id}</small>
                  </td>
                  <td>{String(p.atributos.ESTADO_EVALUACION ?? '—')}</td>
                  <td>
                    {p.documentos} / {p.pendientes}
                  </td>
                  <td>{p.menciones_pas}</td>
                  <td>
                    <a href={`${base}/proyectos/${p.expediente_id}/exportar-json`}>Exportar JSON</a>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
        {!projects.length && (
          <p>El piloto aún no tiene resultados. Las tareas se guardan en PostgreSQL.</p>
        )}
      </section>
      {selected && (
        <section className="panel prep-section">
          <h3>{projects.find((p) => p.expediente_id === selected)?.nombre}</h3>
          <PermitMatrix matrix={matrix} matrixNote={matrixNote} selected={selected} />
          <div className="prep-actions">
            <label>
              Fuente{' '}
              <select value={source} onChange={(e) => setSource(e.target.value)}>
                <option value="TODAS">Todas</option>
                <option value="SEIA">SEIA</option>
                <option value="SNIFA">SNIFA (relación por verificar)</option>
              </select>
            </label>
            <button
              className="button secondary"
              disabled={sending || running}
              onClick={() =>
                void submit(
                  `${base}/proyectos/${selected}/continuar?documentos=8&paginas=25&fuente=${source}`,
                )
              }
            >
              Descargar siguientes 8 documentos
            </button>
            <label>
              Páginas PDF desde{' '}
              <input
                type="number"
                min="1"
                max="600"
                value={from}
                onChange={(e) => setFrom(Number(e.target.value))}
              />
            </label>
            <label>
              hasta{' '}
              <input
                type="number"
                min={from}
                max={Math.min(600, from + 99)}
                value={to}
                onChange={(e) => setTo(Number(e.target.value))}
              />
            </label>
          </div>
          <div className="table-scroll">
            <table className="data-table">
              <thead>
                <tr>
                  <th>Documento / fuente</th>
                  <th>Tipo</th>
                  <th>Descarga</th>
                  <th>Preparación</th>
                </tr>
              </thead>
              <tbody>
                {detail?.documentos.map((d) => (
                  <tr key={d.id}>
                    <td className="prep-title">
                      <a href={safeExternalUrl(d.url)} target="_blank" rel="noreferrer">
                        {d.titulo}
                      </a>
                      {d.metadatos.relacion_expediente === 'NO_VERIFICADA' && (
                        <small>Relación SNIFA por verificar</small>
                      )}
                      {d.mensaje && <small>{d.mensaje}</small>}
                    </td>
                    <td>{d.tipo}</td>
                    <td>
                      {d.estado}
                      {d.version_id && (
                        <small>
                          <a href={`${base}/documentos/${d.id}/original`}>Original conservado</a>
                        </small>
                      )}
                    </td>
                    <td>
                      {d.version_id && (
                        <button
                          className="text-button"
                          disabled={sending || running || from < 1 || to < from || to - from >= 100}
                          onClick={() =>
                            void submit(
                              `${base}/documentos/${d.id}/preparar?desde=${from}&hasta=${to}`,
                            )
                          }
                        >
                          Preparar rango PDF
                        </button>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          <h3>Evidencias literales de permisos</h3>
          <p>
            Estado: NO_DETERMINADO. No equivale a un permiso otorgado. El reglamento solo se
            identifica si aparece expresamente en el contexto.
          </p>
          {detail?.evidencias_pas.length === 0 && (
            <p>
              No hay menciones detectadas en el contenido procesado. Esto no prueba ausencia de
              permisos.
            </p>
          )}
          <div className="prep-evidence">
            {detail?.evidencias_pas.map((e) => (
              <details key={e.id}>
                <summary>
                  PAS {e.articulo} · {e.reglamento} · {e.pagina ? `página PDF ${e.pagina}` : 'HTML'}{' '}
                  · sin validar
                </summary>
                <blockquote>{e.cita}</blockquote>
                <small>
                  {e.titulo} · {e.bloque_id}
                </small>
                <p>
                  <a href={safeExternalUrl(e.url)} target="_blank" rel="noreferrer">
                    Consultar fuente
                  </a>
                </p>
              </details>
            ))}
          </div>
        </section>
      )}
      <section className="panel prep-section">
        <h3>Extracción estructurada del catálogo</h3>
        <p>
          Procesa rangos de hasta 100 páginas con OCR en español e inglés cuando falta texto nativo.
          Conserva el PDF y la extracción anterior.
        </p>
        <div className="prep-actions">
          <label>
            Guía #{' '}
            <input
              type="number"
              min="1"
              value={guia}
              onChange={(e) => setGuia(Number(e.target.value))}
            />
          </label>
          <label>
            Desde{' '}
            <input
              type="number"
              min="1"
              max="600"
              value={from}
              onChange={(e) => setFrom(Number(e.target.value))}
            />
          </label>
          <label>
            Hasta{' '}
            <input
              type="number"
              min={from}
              max="600"
              value={to}
              onChange={(e) => setTo(Number(e.target.value))}
            />
          </label>
          <button
            className="button secondary"
            disabled={sending || running || from < 1 || to < from || to - from >= 100}
            onClick={() =>
              void submit(`${base}/preparaciones/guias/GUIA/${guia}?desde=${from}&hasta=${to}`)
            }
          >
            Preparar guía
          </button>
        </div>
      </section>
      <section className="panel prep-section">
        <h3>Resultados estructurados</h3>
        <div className="table-scroll">
          <table className="data-table">
            <thead>
              <tr>
                <th>Preparación / origen</th>
                <th>Rango solicitado</th>
                <th>OCR / tablas / fragmentos</th>
                <th>Validación</th>
                <th>Acciones</th>
              </tr>
            </thead>
            <tbody>
              {preps.map((p) => (
                <tr key={p.id}>
                  <td>
                    #{p.id} · {p.origen_tipo} v{p.origen_id}
                  </td>
                  <td>
                    {p.parametros.desde}–{p.parametros.hasta} ({p.resumen.paginas} páginas)
                  </td>
                  <td>
                    {p.resumen.paginas_ocr} / {p.resumen.tablas} / {p.resumen.fragmentos}
                  </td>
                  <td>{p.estado}</td>
                  <td>
                    <button
                      className="text-button"
                      disabled={sending}
                      onClick={() => void viewPrep(p.id)}
                    >
                      Ver bloques
                    </button>{' '}
                    · <a href={`${base}/preparaciones/${p.id}/exportar-json`}>JSON</a>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </section>
      {structured && (
        <StructuredPreview structured={structured} page={page} onPageChange={setPage} />
      )}
      <section className="panel prep-section">
        <h3>Tareas y seguimiento</h3>
        <div className="table-scroll">
          <table className="data-table">
            <thead>
              <tr>
                <th>ID / fecha</th>
                <th>Operación</th>
                <th>Estado</th>
                <th>Detalle</th>
              </tr>
            </thead>
            <tbody>
              {tasks.map((t) => (
                <tr key={t.id}>
                  <td>
                    #{t.id}
                    <small>{fmtDate(t.creada_en)}</small>
                  </td>
                  <td>{t.tipo}</td>
                  <td>{t.estado}</td>
                  <td className="prep-title">{t.mensaje}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </section>
    </div>
  );
}

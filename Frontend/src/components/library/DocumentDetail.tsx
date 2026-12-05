import { useEffect, useState, type ReactNode } from 'react';
import {
  ChevronRight,
  ChevronLeft,
  ExternalLink,
  Download,
  AlertTriangle,
  Copy,
  Check,
  FileJson,
  AlignLeft,
  Layers3,
  Clock3,
} from 'lucide-react';
import {
  api,
  fmt,
  fmtDate,
  routes,
  safeExternalUrl,
  type DocumentSummary,
  type DocumentInfo,
  type DocumentMeta,
  type TextPage,
  type Chunk,
  type PdfVersion,
} from '../../api';

type DetailTab = 'texto' | 'metadatos' | 'fragmentos' | 'versiones';
function tag(status?: string | null) {
  return (
    <span
      className={`status-pill ${(status ?? '').toLowerCase() === 'listo' ? 'status-ready' : 'status-review'}`}
    >
      {status === 'LISTO'
        ? 'Sin alertas'
        : status === 'REVISAR'
          ? 'Revisar'
          : status || 'Sin preparar'}
    </span>
  );
}
function TextKey({ label, value }: { label: string; value: ReactNode }) {
  return (
    <div className="kv-row">
      <span>{label}</span>
      <b>{value ?? '—'}</b>
    </div>
  );
}
function CodeCopy({ value }: { value: string }) {
  const [copied, setCopied] = useState(false);
  const copy = async () => {
    try {
      await navigator.clipboard.writeText(value);
      setCopied(true);
      setTimeout(() => setCopied(false), 1400);
    } catch {
      /* insecure context */
    }
  };
  return (
    <button className="icon-action" title="Copiar JSON" onClick={() => void copy()}>
      {copied ? <Check size={16} /> : <Copy size={16} />}
    </button>
  );
}
export default function DocumentDetail({ doc }: { doc: DocumentSummary }) {
  const [info, setInfo] = useState<DocumentInfo | null>(null);
  const [metadata, setMetadata] = useState<DocumentMeta | null>(null);
  const [versions, setVersions] = useState<PdfVersion[]>([]);
  const [page, setPage] = useState(1);
  const [pageData, setPageData] = useState<TextPage | null>(null);
  const [chunk, setChunk] = useState(1);
  const [chunks, setChunks] = useState<Chunk[]>([]);
  const [tab, setTab] = useState<DetailTab>('texto');
  const [error, setError] = useState('');
  const [loading, setLoading] = useState(true);
  const [subLoading, setSubLoading] = useState(false);
  const t = doc.tipo_documento,
    id = doc.id_documento;
  // Los reinicios se hacen durante el render cuando cambia el documento, la página, el fragmento o
  // la pestaña (patrón de React para ajustar el estado cuando cambia un valor), no en los efectos.
  const documento = `${t}/${id}`;
  const [documentoPrevio, setDocumentoPrevio] = useState(documento);
  if (documento !== documentoPrevio) {
    setDocumentoPrevio(documento);
    setInfo(null);
    setMetadata(null);
    setVersions([]);
    setPage(1);
    setChunk(1);
    setPageData(null);
    setChunks([]);
    setTab('texto');
    setError('');
    setLoading(true);
  }
  const pedidoTexto = tab === 'texto' ? `${documento}|${page}` : null;
  const [pedidoTextoPrevio, setPedidoTextoPrevio] = useState<string | null>(null);
  if (pedidoTexto !== pedidoTextoPrevio) {
    setPedidoTextoPrevio(pedidoTexto);
    if (pedidoTexto !== null) {
      setPageData(null);
      setSubLoading(true);
    }
  }
  const pedidoFragmentos = tab === 'fragmentos' ? `${documento}|${chunk}` : null;
  const [pedidoFragmentosPrevio, setPedidoFragmentosPrevio] = useState<string | null>(null);
  if (pedidoFragmentos !== pedidoFragmentosPrevio) {
    setPedidoFragmentosPrevio(pedidoFragmentos);
    if (pedidoFragmentos !== null) {
      setChunks([]);
      setSubLoading(true);
    }
  }

  useEffect(() => {
    let cancel = false;
    const controller = new AbortController();
    const options = { signal: controller.signal };
    void Promise.allSettled([
      api<DocumentInfo>(routes.document(t, id), options),
      api<DocumentMeta>(routes.metadata(t, id), options),
      api<PdfVersion[]>(routes.versions(t, id), options),
    ]).then(([i, m, v]) => {
      if (cancel) return;
      if (i.status === 'fulfilled') setInfo(i.value);
      if (m.status === 'fulfilled') setMetadata(m.value);
      if (v.status === 'fulfilled') setVersions(v.value);
      if (i.status === 'rejected' || m.status === 'rejected')
        setError('No se pudieron cargar algunos datos de este documento.');
      setLoading(false);
    });
    return () => {
      cancel = true;
      controller.abort();
    };
  }, [t, id]);
  useEffect(() => {
    if (tab !== 'texto') return;
    let cancelled = false;
    void api<TextPage[]>(routes.pages(t, id, page))
      .then((p) => {
        if (!cancelled) setPageData(p[0] ?? null);
      })
      .catch(() => {
        if (!cancelled) setError('Error al leer página normalizada.');
      })
      .finally(() => {
        if (!cancelled) setSubLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [t, id, page, tab]);
  useEffect(() => {
    if (tab !== 'fragmentos') return;
    let cancelled = false;
    void api<Chunk[]>(routes.chunks(t, id, chunk))
      .then((c) => {
        if (!cancelled) setChunks(c);
      })
      .catch(() => {
        if (!cancelled) setError('Error al leer fragmentos.');
      })
      .finally(() => {
        if (!cancelled) setSubLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [t, id, chunk, tab]);
  const pdf = routes.pdf(t, id);
  const original = safeExternalUrl(info?.url_pdf);
  const metadataJson = JSON.stringify(metadata?.documento ?? {}, null, 2);
  const totalPages = info?.total_paginas || doc.paginas || 1;
  return (
    <div className="detail-panel">
      <div className="detail-head-top">
        <div className="detail-type">
          <span className="doc-label">
            {t === 'GUIA' ? 'GUÍA' : 'CRITERIO'} · {id}
          </span>
          {tag(info?.preparacion_estado ?? doc.estado)}
        </div>
        <h3>{doc.nombre}</h3>
        <div className="detail-actions">
          {info?.version_id && (
            <a href={routes.exportJson(t, id)} className="button secondary">
              <FileJson size={16} /> Exportar JSON
            </a>
          )}
          <a href={pdf} target="_blank" rel="noreferrer" className="button primary">
            <Download size={16} /> Descargar PDF
          </a>
          {original && (
            <a href={original} target="_blank" rel="noreferrer" className="button secondary">
              Ver fuente SEA <ExternalLink size={16} />
            </a>
          )}
        </div>
      </div>
      {error && (
        <div className="inline-error">
          <AlertTriangle size={16} />
          {error}
        </div>
      )}
      <div className="detail-kpis">
        <div>
          <span>Páginas</span>
          <strong>{fmt(info?.total_paginas ?? doc.paginas)}</strong>
        </div>
        <div>
          <span>Fragmentos</span>
          <strong>{fmt(info?.total_fragmentos ?? doc.fragmentos)}</strong>
        </div>
        <div>
          <span>Páginas sin texto</span>
          <strong>{fmt(info?.paginas_sin_texto ?? doc.paginas_sin_texto)}</strong>
        </div>
        <div>
          <span>Versión</span>
          <strong>{info?.version_id ? `#${info.version_id}` : '—'}</strong>
        </div>
      </div>
      <div className="info-line">
        <Clock3 size={16} />
        <span>
          Descargado: <b>{fmtDate(info?.pdf_descargado_en ?? doc.pdf_descargado_en)}</b>
        </span>
        <span>·</span>
        <span>
          Preparado: <b>{fmtDate(info?.preparado_en ?? doc.preparado_en)}</b>
        </span>
      </div>
      <div className="detail-tabs" role="tablist">
        {(
          [
            { v: 'texto', label: 'Texto limpio', Icon: AlignLeft },
            { v: 'metadatos', label: 'JSON y metadatos', Icon: FileJson },
            { v: 'fragmentos', label: 'Fragmentos', Icon: Layers3 },
            { v: 'versiones', label: 'Versiones', Icon: Clock3 },
          ] as const
        ).map(({ v, label, Icon }) => (
          <button
            role="tab"
            aria-selected={tab === v}
            key={v}
            className={tab === v ? 'selected' : ''}
            onClick={() => setTab(v)}
          >
            <Icon size={15} />
            {label}
          </button>
        ))}
      </div>
      {loading ? (
        <div className="blank-state">Cargando documento…</div>
      ) : tab === 'texto' ? (
        <div className="reader-section">
          <div className="reader-toolbar">
            <div>
              <strong>Texto normalizado</strong>
              <small>
                Página {page} de {totalPages}
              </small>
            </div>
            <div className="reader-controls">
              <button
                className="icon-action"
                disabled={page <= 1}
                onClick={() => setPage((p) => p - 1)}
                aria-label="Página anterior"
              >
                <ChevronLeft size={18} />
              </button>
              <input
                aria-label="Número de página"
                value={page}
                type="number"
                min="1"
                max={totalPages}
                onChange={(e) =>
                  setPage(Math.max(1, Math.min(totalPages, Number(e.target.value) || 1)))
                }
              />
              <button
                className="icon-action"
                disabled={page >= totalPages}
                onClick={() => setPage((p) => p + 1)}
                aria-label="Página siguiente"
              >
                <ChevronRight size={18} />
              </button>
            </div>
          </div>
          {pageData?.alertas?.length ? (
            <div className="page-alert">
              <AlertTriangle size={15} /> Alertas: {pageData.alertas.join(' · ')}
            </div>
          ) : null}
          <pre className="reader-text">
            {subLoading
              ? 'Leyendo página…'
              : pageData?.texto_limpio ||
                'No hay texto normalizado en esta página. Puede contener elementos visuales o escaneados.'}
          </pre>
          <div className="reader-footer">
            {fmt(pageData?.caracteres)} caracteres extraídos en esta página · Conserva referencia al
            PDF original
          </div>
        </div>
      ) : tab === 'metadatos' ? (
        <div className="meta-section">
          <div className="kv-grid">
            <TextKey label="Categoría" value={metadata?.documento.tipo_categoria || '—'} />
            <TextKey
              label="Año de publicación"
              value={metadata?.documento.anio_publicacion || '—'}
            />
            <TextKey label="Vigencia" value={metadata?.documento.vigencia || '—'} />
            <TextKey label="Última revisión del índice" value={fmtDate(metadata?.revisado_en)} />
            <TextKey
              label="Última modificación del índice"
              value={fmtDate(metadata?.actualizado_en)}
            />
            <TextKey
              label="Resolución"
              value={
                <span className="long-value">{String(metadata?.documento.resolucion || '—')}</span>
              }
            />
          </div>
          <div className="code-title">
            <span>JSON original del catálogo</span>
            <CodeCopy value={metadataJson} />
          </div>
          <pre className="json-code">{metadataJson}</pre>
          <div className="hash-box">
            <small>SHA-256 PDF</small>
            <code>{info?.sha256_pdf ?? '—'}</code>
          </div>
        </div>
      ) : tab === 'fragmentos' ? (
        <div className="chunk-section">
          <div className="reader-toolbar">
            <div>
              <strong>Fragmentos preparados para recuperación</strong>
              <small>No son embeddings. Conservan página y posición de origen.</small>
            </div>
            <div className="reader-controls">
              <button
                className="icon-action"
                disabled={chunk <= 1}
                onClick={() => setChunk(Math.max(1, chunk - 5))}
              >
                <ChevronLeft size={18} />
              </button>
              <span className="chunk-counter">Desde #{chunk}</span>
              <button
                className="icon-action"
                disabled={chunks.length < 5}
                onClick={() => setChunk(chunk + 5)}
              >
                <ChevronRight size={18} />
              </button>
            </div>
          </div>
          {subLoading ? (
            <div className="blank-state">Leyendo fragmentos…</div>
          ) : chunks.length ? (
            chunks.map((c) => (
              <article className="chunk-card" key={c.orden}>
                <div className="chunk-header">
                  <b>Fragmento #{c.orden}</b>
                  <span>
                    Páginas {c.pagina_inicio}–{c.pagina_fin}
                  </span>
                </div>
                <p>{c.texto}</p>
                <small>
                  Posiciones {c.offset_inicio}–{c.offset_fin}
                </small>
              </article>
            ))
          ) : (
            <div className="blank-state">No se encontraron fragmentos en este rango.</div>
          )}
        </div>
      ) : (
        <div className="version-section">
          {versions.length ? (
            versions.map((v) => (
              <div className="version-item" key={v.version_id}>
                <div>
                  <div className="version-top">
                    <b>Versión #{v.version_id}</b>
                    {v.es_actual && <span className="status-pill status-ready">Actual</span>}
                  </div>
                  <span>
                    Descargada: {fmtDate(v.procesado_en)} · Verificada: {fmtDate(v.verificado_en)}
                  </span>
                  <small>
                    {fmt(v.paginas)} páginas · {(v.tamano_bytes / 1024 / 1024).toFixed(1)} MiB
                  </small>
                </div>
                <code>{v.sha256_pdf?.slice(0, 22)}…</code>
              </div>
            ))
          ) : (
            <div className="blank-state">Sin versiones registradas.</div>
          )}
        </div>
      )}
    </div>
  );
}

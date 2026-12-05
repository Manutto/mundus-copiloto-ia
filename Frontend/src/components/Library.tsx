import { useEffect, useMemo, useRef, useState } from 'react';
import {
  Search,
  SlidersHorizontal,
  FileText,
  ChevronRight,
  BookOpen,
  AlertTriangle,
  RefreshCw,
} from 'lucide-react';
import { api, fmt, routes, type DocumentSummary, type DocType, type SearchHit } from '../api';
import DocumentDetail from './library/DocumentDetail';

export default function Library({
  docs,
  loading,
  error,
  onRefresh,
}: {
  docs: DocumentSummary[];
  loading: boolean;
  error: string;
  onRefresh: () => void;
}) {
  const [term, setTerm] = useState('');
  const [filter, setFilter] = useState<'TODOS' | DocType>('TODOS');
  const [quality, setQuality] = useState<'TODOS' | 'REVISAR' | 'LISTO'>('TODOS');
  const [selected, setSelected] = useState<string | null>(() =>
    sessionStorage.getItem('mundus-select-doc'),
  );
  const [searchMode, setSearchMode] = useState<'catalogo' | 'contenido'>('catalogo');
  const [hits, setHits] = useState<SearchHit[]>([]);
  const [searchBusy, setSearchBusy] = useState(false);
  const [searchError, setSearchError] = useState('');
  const searchRequest = useRef<AbortController | null>(null);
  useEffect(() => () => searchRequest.current?.abort(), []);
  const filtered = useMemo(
    () =>
      docs.filter(
        (d) =>
          (filter === 'TODOS' || d.tipo_documento === filter) &&
          (quality === 'TODOS' || d.estado === quality) &&
          `${d.nombre} ${d.id_documento}`
            .toLocaleLowerCase('es-CL')
            .includes(term.toLocaleLowerCase('es-CL')),
      ),
    [docs, filter, quality, term],
  );
  // Si no hay documento elegido (o ya no está en la lista), se elige el primero durante el render
  // (patrón de React para ajustar el estado cuando cambia un valor), no dentro de un efecto.
  if (
    docs.length &&
    (!selected || !docs.some((d) => `${d.tipo_documento}/${d.id_documento}` === selected))
  )
    setSelected(`${docs[0].tipo_documento}/${docs[0].id_documento}`);
  const active = docs.find((d) => `${d.tipo_documento}/${d.id_documento}` === selected);
  const selectDoc = (d: DocumentSummary) => {
    const k = `${d.tipo_documento}/${d.id_documento}`;
    setSelected(k);
    sessionStorage.setItem('mundus-select-doc', k);
  };
  const searchContent = async (value: string) => {
    searchRequest.current?.abort();
    if (!value.trim()) {
      setHits([]);
      setSearchBusy(false);
      return;
    }
    const controller = new AbortController();
    searchRequest.current = controller;
    setSearchBusy(true);
    setSearchError('');
    try {
      const result = await api<SearchHit[]>(routes.search(value.trim()), {
        signal: controller.signal,
      });
      if (!controller.signal.aborted) setHits(result);
    } catch (e) {
      if (!controller.signal.aborted)
        setSearchError(e instanceof Error ? e.message : 'Error de búsqueda');
    } finally {
      if (!controller.signal.aborted) setSearchBusy(false);
    }
  };
  return (
    <div className="main-in library-view">
      <div className="section-heading">
        <div>
          <div className="eyebrow">FUENTES OFICIALES · SEA</div>
          <h2>Biblioteca documental</h2>
          <p>Explora documentos, versiones, texto extraído y fragmentos preparados.</p>
        </div>
        <button className="button secondary" onClick={onRefresh}>
          <RefreshCw size={16} /> Actualizar
        </button>
      </div>
      {error && (
        <div className="inline-error">
          <AlertTriangle size={17} />
          {error}
        </div>
      )}
      <div className="library-layout">
        <aside className="doc-sidebar panel">
          <div className="doc-sidebar-head">
            <div>
              <h3>Documentos</h3>
              <span>
                {filtered.length} de {docs.length} registros
              </span>
            </div>
            <span className="square-mini">
              <BookOpen size={19} />
            </span>
          </div>
          <div className="lib-search-box">
            <Search size={18} />
            <input
              placeholder={
                searchMode === 'catalogo' ? 'Buscar por nombre o ID…' : 'Buscar dentro de los PDF…'
              }
              value={term}
              onChange={(e) => setTerm(e.target.value)}
              onKeyDown={(e) => {
                if (e.key === 'Enter' && searchMode === 'contenido') void searchContent(term);
              }}
              aria-label="Buscar documentos"
            />
            {searchMode === 'contenido' && (
              <button title="Buscar contenido" onClick={() => void searchContent(term)}>
                <ChevronRight size={18} />
              </button>
            )}
          </div>
          <div className="search-switch">
            <button
              className={searchMode === 'catalogo' ? 'active' : ''}
              onClick={() => {
                setSearchMode('catalogo');
                setHits([]);
              }}
            >
              Por título
            </button>
            <button
              className={searchMode === 'contenido' ? 'active' : ''}
              onClick={() => setSearchMode('contenido')}
            >
              En el texto
            </button>
          </div>
          {searchMode === 'catalogo' ? (
            <>
              <div className="filter-line">
                <SlidersHorizontal size={16} />
                <select
                  value={filter}
                  aria-label="Tipo de documento"
                  onChange={(e) => setFilter(e.target.value as typeof filter)}
                >
                  <option value="TODOS">Todos los tipos</option>
                  <option value="GUIA">Guías</option>
                  <option value="CRITERIO">Criterios</option>
                </select>
                <select
                  aria-label="Estado de calidad"
                  value={quality}
                  onChange={(e) => setQuality(e.target.value as typeof quality)}
                >
                  <option value="TODOS">Toda calidad</option>
                  <option value="REVISAR">Revisar</option>
                  <option value="LISTO">Sin alertas</option>
                </select>
              </div>
              <div className="doc-list">
                {loading ? (
                  <div className="blank-state">Cargando catálogo…</div>
                ) : filtered.length ? (
                  filtered.map((d) => (
                    <button
                      key={`${d.tipo_documento}/${d.id_documento}`}
                      onClick={() => selectDoc(d)}
                      className={`doc-row ${selected === `${d.tipo_documento}/${d.id_documento}` ? 'active' : ''}`}
                    >
                      <span className="doc-row-symbol">
                        <FileText size={18} />
                      </span>
                      <span className="doc-row-main">
                        <b>{d.nombre}</b>
                        <span>
                          {d.tipo_documento === 'GUIA' ? 'Guía' : 'Criterio'} #{d.id_documento} ·{' '}
                          {fmt(d.paginas)} pág.
                        </span>
                      </span>
                      <span className={`mini-dot ${d.estado === 'LISTO' ? 'green' : 'orange'}`} />
                    </button>
                  ))
                ) : (
                  <div className="blank-state">No hay documentos para estos filtros.</div>
                )}
              </div>
            </>
          ) : (
            <div className="doc-list">
              <div className="search-instruction">
                Introduce un término y pulsa Enter o la flecha para buscar en los fragmentos
                almacenados.
              </div>
              {searchBusy ? (
                <div className="blank-state">Buscando…</div>
              ) : searchError ? (
                <div className="inline-error">{searchError}</div>
              ) : (
                hits.map((h, i) => (
                  <button
                    className="search-hit"
                    key={`${h.tipo_documento}-${h.id_documento}-${h.orden}-${i}`}
                    onClick={() => {
                      const d = docs.find(
                        (x) =>
                          x.id_documento === h.id_documento &&
                          x.tipo_documento === h.tipo_documento,
                      );
                      if (d) selectDoc(d);
                    }}
                  >
                    <strong>{h.nombre}</strong>
                    <small>
                      Fragmento #{h.orden} · página {h.pagina_inicio}
                    </small>
                    <p>{h.vista_previa?.slice(0, 230)}…</p>
                  </button>
                ))
              )}
            </div>
          )}
        </aside>
        <section className="panel doc-content">
          {active ? (
            <DocumentDetail key={`${active.tipo_documento}/${active.id_documento}`} doc={active} />
          ) : (
            <div className="selection-empty">
              <BookOpen size={35} />
              <h3>Selecciona un documento</h3>
              <p>Explora los metadatos, el texto limpio y sus versiones almacenadas.</p>
            </div>
          )}
        </section>
      </div>
    </div>
  );
}

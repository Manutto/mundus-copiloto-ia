import type { DocType } from '../types/catalog';
import type { Bounds } from '../types/projects';

export const routes = {
  audit: '/api/guias/preparacion/auditoria',
  docs: '/api/guias/preparacion/documentos?limite=500',
  document: (tipo: DocType, id: number) => `/api/guias/preparacion/documentos/${tipo}/${id}`,
  exportJson: (tipo: DocType, id: number) =>
    `/api/guias/preparacion/documentos/${tipo}/${id}/exportar-json`,
  metadata: (tipo: DocType, id: number) => `/api/guias/${tipo}/${id}`,
  pages: (tipo: DocType, id: number, from: number) =>
    `/api/guias/preparacion/documentos/${tipo}/${id}/paginas?desde=${from}&limite=1`,
  chunks: (tipo: DocType, id: number, from: number) =>
    `/api/guias/preparacion/documentos/${tipo}/${id}/fragmentos?desde=${from}&limite=5`,
  versions: (tipo: DocType, id: number) => `/api/guias/${tipo}/${id}/pdf/versiones`,
  pdf: (tipo: DocType, id: number) => `/api/guias/${tipo}/${id}/pdf/original`,
  syncs: '/api/guias/sincronizaciones?limite=20',
  batches: '/api/guias/pdf/lotes?limite=10',
  search: (q: string) => `/api/guias/preparacion/buscar?q=${encodeURIComponent(q)}&limite=20`,
  area: (b: Bounds, tipo: string, limite: number) =>
    `/api/proyectos/area?${new URLSearchParams({ ...Object.fromEntries(Object.entries(b).map(([k, v]) => [k, String(v)])), tipo, limite: String(limite) })}`,
  projectFilters: '/api/proyectos/filtros',
  // Proyecto Mundus versionado (contrato C2, D14)
  mundusCatalogo: '/api/mundus/sdi/catalogo',
  mundusProyectos: '/api/mundus/proyectos',
  mundusProyecto: (id: number) => `/api/mundus/proyectos/${id}`,
  mundusVersiones: (id: number) => `/api/mundus/proyectos/${id}/versiones`,
  mundusVersion: (id: number, version: number) =>
    `/api/mundus/proyectos/${id}/versiones/${version}`,
  // Pre-informe (B10/B13)
  mundusPreinformes: (proyectoId: number) => `/api/mundus/proyectos/${proyectoId}/preinformes`,
  mundusPreinforme: (id: number) => `/api/mundus/preinformes/${id}`,
  mundusPreinformeDocx: (id: number) => `/api/mundus/preinformes/${id}/docx`,
  mundusPreinformeExcel: (id: number) => `/api/mundus/preinformes/${id}/faltantes.xlsx`,
  projects: (
    region: string,
    anio: string,
    tipo: string,
    limite: number,
    bounds: Bounds | null,
    nombre = '',
  ) => {
    const params = new URLSearchParams({ tipo, limite: String(limite) });
    if (region) params.set('region', region);
    if (anio) params.set('anio', anio);
    if (nombre.trim()) params.set('nombre', nombre.trim());
    if (bounds) Object.entries(bounds).forEach(([key, value]) => params.set(key, String(value)));
    return `/api/proyectos/buscar?${params}`;
  },
};

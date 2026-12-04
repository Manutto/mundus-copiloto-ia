export interface Quality {
  paginas: number;
  paginas_sin_texto: number;
  paginas_texto_escaso: number;
  paginas_con_alertas: number;
  fragmentos: number;
  caracteres_limpios: number;
}
export interface Audit {
  documentos_indice: number;
  pdf_actuales: number;
  pdf_preparados: number;
  totales_calidad: Quality;
  documentos_por_estado: { estado: string; cantidad: number }[];
  algoritmo: string;
  nota: string;
}
export type DocType = 'GUIA' | 'CRITERIO';
export interface DocumentSummary {
  tipo_documento: DocType;
  id_documento: number;
  nombre: string;
  version_id: number | null;
  pdf_descargado_en: string | null;
  preparado_en: string | null;
  estado: string | null;
  paginas: number | null;
  paginas_sin_texto: number | null;
  paginas_texto_escaso: number | null;
  paginas_alertas: number | null;
  fragmentos: number | null;
  caracteres_limpios: number | null;
}
export interface DocumentInfo {
  tipo_documento: DocType;
  id_documento: number;
  nombre: string;
  version_id: number | null;
  url_pdf: string | null;
  sha256_pdf: string | null;
  pdf_descargado_en: string | null;
  verificado_en: string | null;
  preparacion_estado: string | null;
  algoritmo: string | null;
  preparado_en: string | null;
  total_paginas: number | null;
  paginas_sin_texto: number | null;
  paginas_texto_escaso: number | null;
  paginas_alertas: number | null;
  total_fragmentos: number | null;
  caracteres_limpios: number | null;
}
export interface DocumentMeta {
  documento: Record<string, unknown> & {
    vigencia?: string;
    resolucion?: string;
    anio_publicacion?: number;
    tipo_categoria?: string;
    enlaces?: Record<string, string>;
  };
  presente_en_indice: boolean;
  actualizado_en: string;
  revisado_en: string;
}
export interface TextPage {
  pagina: number;
  caracteres: number;
  alertas: string[];
  texto_limpio: string;
}
export interface Chunk {
  orden: number;
  pagina_inicio: number;
  pagina_fin: number;
  offset_inicio: number;
  offset_fin: number;
  texto: string;
  sha256_texto: string;
  algoritmo: string;
  version_id: number;
}
export interface PdfVersion {
  version_id: number;
  sha256_pdf: string;
  url_pdf: string;
  paginas: number;
  paginas_sin_texto: number;
  caracteres: number;
  tamano_bytes: number;
  procesado_en: string;
  verificado_en: string;
  es_actual: boolean;
}
export interface SearchHit {
  tipo_documento: DocType;
  id_documento: number;
  nombre: string;
  pagina_inicio: number;
  pagina_fin: number;
  orden: number;
  vista_previa: string;
  relevancia: number;
}
export interface SyncRecord {
  id: number;
  iniciada_en: string;
  finalizada_en: string | null;
  estado: string;
  url_excel: string | null;
  total: number;
  nuevos: number;
  actualizados: number;
  sin_cambios: number;
  ausentes: number;
  mensaje: string | null;
}
export interface PdfBatch {
  lote_id: number;
  estado: string;
  modo: string;
  iniciado_en: string;
  finalizado_en?: string;
  total: number;
  procesados: number;
  nuevas: number;
  errores: number;
  ya_procesados: number;
  pendientes: number;
}

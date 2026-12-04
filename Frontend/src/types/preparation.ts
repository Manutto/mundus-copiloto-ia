export interface PreparedProject {
  expediente_id: string;
  nombre: string;
  documentos: number;
  pendientes: number;
  menciones_pas: number;
  atributos: Record<string, unknown>;
}
export interface SourceDocument {
  id: number;
  titulo: string;
  url: string;
  tipo: string;
  estado: string;
  mensaje?: string;
  version_id: number | null;
  metadatos: Record<string, unknown>;
}
export interface PermitEvidence {
  id: number;
  articulo: string;
  reglamento: string;
  estado: string;
  cita: string;
  pagina: number;
  bloque_id: string;
  url: string;
  titulo: string;
  tipo_documento: string;
  validado_humano: boolean;
}
export interface PreparationTask {
  id: number;
  tipo: string;
  estado: string;
  mensaje: string;
  creada_en: string;
}
export interface PreparationSummary {
  id: number;
  origen_tipo: string;
  origen_id: string;
  estado: string;
  parametros: { desde: number; hasta: number };
  resumen: {
    paginas: number;
    paginas_ocr: number;
    tablas: number;
    fragmentos: number;
    paginas_con_alertas: number;
  };
}
export interface DocumentBlock {
  id: string;
  tipo: string;
  texto: string;
  alertas: string[];
  filas?: (string | null)[][];
}
export interface StructuredDocument {
  total_paginas_pdf: number;
  cobertura_completa: boolean;
  paginas: {
    pagina_pdf: number;
    metodo: string;
    texto_nativo_original: string;
    alertas: string[];
    bloques: DocumentBlock[];
  }[];
}
export interface GuideSection {
  id: string;
  titulo: string;
  categoria: string;
  fragmentos: { pagina_pdf: number; texto: string }[];
}
export interface PermitMatrixData {
  preparado_en: string;
  actualizacion_pendiente: boolean;
  permisos: {
    articulo: string;
    reglamento_en_citas: string;
    estado_permiso: string;
    evidencias: (PermitEvidence & { lectura_candidata: string })[];
    guias_referencia: {
      guia_pas_id: number;
      compatibilidad_normativa: string;
      guia: {
        nombre: string;
        vigencia: string;
        anio_publicacion: number;
        url_pdf: string;
        secciones: GuideSection[];
      };
    }[];
    pendientes: string[];
  }[];
}

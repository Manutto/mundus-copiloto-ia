export type RcaCoverage = {
  total_paginas_pdf: number;
  paginas_procesadas: number;
  paginas_ocr: number;
  paginas_para_revisar_legibilidad: unknown[];
};
export type RcaResolution = {
  campos_sin_delimitar?: string[];
  estado: string;
  mensaje?: string;
  extraccion_id?: number;
  cobertura?: RcaCoverage;
};
export type RcaJob = {
  id: number;
  estado: string;
  mensaje?: string;
  resultado?: {
    procesados: number;
    seleccionados: number;
    proyectos: {
      expediente_id: string;
      nombre?: string;
      estado: string;
      mensaje?: string;
      resoluciones?: RcaResolution[];
    }[];
  };
};
export type SavedRca = {
  id: number;
  expediente_id: string;
  nombre: string;
  cobertura: RcaCoverage;
};
export type RcaFragment = { pagina_pdf: number; texto: string; metodo: string };
export type RcaSection = {
  estado: string;
  secciones: { encabezado: string; fragmentos: RcaFragment[] }[];
};
export type RcaExtraction = {
  id: number;
  datos: {
    nombre_proyecto: string;
    region: { nombre: string; codigo: string };
    descripcion_proyecto: RcaSection;
    impactos: RcaSection;
    pas: RcaSection;
    menciones_pas: { articulo: string; pagina_pdf: number; texto: string }[];
    nota_pas: string;
    nota_extraccion: string;
    menciones_region_rca?: { nombre: string; pagina_pdf: number; texto: string }[];
    cobertura: RcaCoverage;
    original: { documento_id: number; version_id: number };
    paginas: {
      pagina_pdf: number;
      metodo: string;
      texto_nativo_original?: string;
      bloques: { id: string; texto: string }[];
    }[];
  };
};

export interface Project {
  tipo: 'DIA' | 'EIA';
  attributes: Record<string, string | number | null>;
  geometry: { x: number; y: number } | null;
}
export interface ProjectResult {
  area: Bounds | null;
  filtros?: {
    region: string | null;
    anio: number | null;
    nombre?: string | null;
    campo_anio: string;
    estados?: string[];
  };
  total_obtenidos: number;
  capas: {
    tipo: string;
    obtenidos: number;
    puede_haber_mas: boolean;
    limite_revision_nombre?: boolean;
  }[];
  proyectos: Project[];
}
export interface Bounds {
  minLon: number;
  minLat: number;
  maxLon: number;
  maxLat: number;
}
export interface ProjectFilters {
  regiones: { codigo: string; nombre: string }[];
  anio_minimo: number;
  anio_maximo: number;
  campo_anio: string;
}

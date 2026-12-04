// Contrato C2 (proyecto SDI versionado) y respuestas de /api/mundus. Ver docs/contratos/.

export type EstadoCampo = 'DISPONIBLE' | 'PENDIENTE' | 'NO_APLICA';
export type TipoIngreso = 'DIA' | 'EIA';
export type MotivoEdicion =
  | 'CAMBIO_PROYECTO'
  | 'ANTECEDENTES_FALTANTES'
  | 'REVISION_CLIENTE'
  | 'LEVANTAMIENTO_COMENTARIOS';
export type MotivoCambio = 'CREACION' | MotivoEdicion;
export type TipoCampo = 'texto' | 'numero' | 'fecha' | 'archivo';

export interface CampoSdi {
  codigo: string;
  seccionDdp: string | null;
  estado: EstadoCampo;
  valor: string | null;
  unidad: string | null;
  responsable?: string | null;
  fechaEntrega?: string | null; // AAAA-MM-DD
  observacion?: string | null;
}

export interface Tipologia {
  literal: string;
  descripcion: string | null;
}

/** C2. En una solicitud el servidor ignora proyectoId, version, motivoCambio (POST) y creadoEn. */
export interface ProyectoSdi {
  proyectoId: number | null;
  version: number | null;
  motivoCambio: MotivoCambio | null;
  creadoPor: string | null;
  creadoEn: string | null;
  nombre: string;
  tipoIngreso: TipoIngreso;
  tipologia: Tipologia;
  regiones: string[];
  comunas: string[];
  pasActivos: string[];
  campos: CampoSdi[];
}

export interface ProyectoResumen {
  proyectoId: number;
  nombre: string;
  tipoIngreso: TipoIngreso;
  tipologiaLiteral: string;
  regiones: string[];
  versionActual: number;
  creadoEn: string;
  actualizadoEn: string;
}

export interface VersionResumen {
  version: number;
  motivoCambio: MotivoCambio;
  creadoPor: string;
  creadoEn: string;
}

// GET /api/mundus/sdi/catalogo

export interface CampoCatalogo {
  codigo: string;
  bloque: string;
  origen: 'SDI' | 'APP';
  etiqueta: string;
  tipo: TipoCampo;
  unidad: string | null;
  seccionDdp: string | null;
  pas: string | null;
  obligatorio: boolean;
  descripcion: string;
  ayuda: string | null;
  largoMin?: number;
  largoMax?: number;
}

export interface BloqueCatalogo {
  codigo: string;
  orden: number;
  titulo: string;
  pas: string | null;
}

export interface SeccionDdp {
  codigo: string;
  padre: string | null;
  titulo: string;
  mvp: boolean;
}

export interface RegionOficial {
  nombre: string;
  codigoSeia: string;
}

export interface CatalogoRespuesta {
  catalogo: { version: string; bloques: BloqueCatalogo[]; campos: CampoCatalogo[] };
  estructura: { version: string; secciones: SeccionDdp[] };
  regiones: RegionOficial[];
}

// Errores: ProblemDetail (RFC 9457) con la lista "errores" de la API Mundus.

export interface ErrorCampo {
  campo: string;
  mensaje: string;
}

export interface ProblemDetail {
  type?: string;
  title?: string;
  status: number;
  detail?: string;
  errores?: ErrorCampo[];
}

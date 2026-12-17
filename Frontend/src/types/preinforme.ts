// Contrato C4 (sección generada) y respuestas del pre-informe (B10). Ver docs/contratos/.

export type EstadoSeccion = 'RESPALDADA' | 'PARCIAL' | 'SIN_INFORMACION';
export type EstadoPreinforme = 'GENERANDO' | 'COMPLETO' | 'ERROR';

export interface Faltante {
  dato: string;
  motivo: string;
  decisionDependiente: string;
  responsableSugerido: string;
}

/** Fragmentos del RAG que respaldan un párrafo (1 = primer párrafo del texto). */
export interface Evidencia {
  parrafo: number;
  fragmentoIds: string[];
}

export interface MetadatosSeccion {
  modelo: string;
  usoRespaldo: boolean;
  tokensEntrada: number;
  tokensSalida: number;
  latenciaMs: number;
  evidenciasDescartadas: number;
}

/** C4 */
export interface SeccionGenerada {
  codigo: string;
  titulo: string;
  estado: EstadoSeccion;
  texto: string;
  faltantes: Faltante[];
  evidencias: Evidencia[];
  metadatos: MetadatosSeccion;
}

/** GET /api/mundus/preinformes/{id} */
export interface Preinforme {
  id: number;
  proyectoId: number;
  proyectoVersion: number;
  version: number;
  estado: EstadoPreinforme;
  seccionesTotal: number;
  seccionesListas: number;
  secciones: SeccionGenerada[];
  versionAgente: string | null;
}

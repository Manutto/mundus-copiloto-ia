import type {
  EstadoPreinforme,
  EstadoSeccion,
  MetadatosSeccion,
  Preinforme,
  SeccionGenerada,
} from '../types/preinforme';

/** Sección C4 de prueba. */
export function seccion(
  codigo: string,
  estado: EstadoSeccion,
  metadatos: Partial<MetadatosSeccion> = {},
  faltantes = 0,
  texto = `Texto de la sección ${codigo}.`,
): SeccionGenerada {
  return {
    codigo,
    titulo: `Título ${codigo}`,
    estado,
    texto,
    faltantes: Array.from({ length: faltantes }, (_, i) => ({
      dato: `Dato ${codigo}-${i + 1}`,
      motivo: 'No informado en la SDI',
      decisionDependiente: `Completar ${codigo}`,
      responsableSugerido: 'Titular',
    })),
    evidencias: [],
    metadatos: {
      modelo: 'fake-mundus-v1',
      usoRespaldo: false,
      tokensEntrada: 0,
      tokensSalida: 0,
      latenciaMs: 0,
      evidenciasDescartadas: 0,
      ...metadatos,
    },
  };
}

export function preinforme(
  estado: EstadoPreinforme,
  secciones: SeccionGenerada[],
  total = 3,
  id = 5,
): Preinforme {
  return {
    id,
    proyectoId: 29,
    proyectoVersion: 1,
    version: 1,
    estado,
    seccionesTotal: total,
    seccionesListas: secciones.length,
    secciones,
    versionAgente: 'mock-0.1.0',
  };
}

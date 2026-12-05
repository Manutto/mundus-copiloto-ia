import type { CatalogoRespuesta, ProyectoSdi } from '../types/mundus';

/** Catálogo SDI reducido para las pruebas: dos bloques generales y uno del PAS 138. */
export const CATALOGO_PRUEBA: CatalogoRespuesta = {
  catalogo: {
    version: 'prueba',
    bloques: [
      { codigo: 'DATOS_PROYECTO', orden: 1, titulo: 'Datos del proyecto', pas: null },
      { codigo: 'PAS_138', orden: 2, titulo: 'PAS 138', pas: '138' },
    ],
    campos: [
      {
        codigo: 'nombre_proyecto',
        bloque: 'DATOS_PROYECTO',
        origen: 'SDI',
        etiqueta: 'Nombre del proyecto (SDI)',
        tipo: 'texto',
        unidad: null,
        seccionDdp: '1.3.1',
        pas: null,
        obligatorio: true,
        descripcion: 'Nombre con el que se ingresa al SEIA.',
        ayuda: null,
      },
      {
        codigo: 'vida_util',
        bloque: 'DATOS_PROYECTO',
        origen: 'SDI',
        etiqueta: 'Vida útil',
        tipo: 'numero',
        unidad: 'años',
        seccionDdp: '1.3.6',
        pas: null,
        obligatorio: false,
        descripcion: 'Vida útil del proyecto.',
        ayuda: null,
      },
      {
        codigo: 'caudal_aguas_servidas',
        bloque: 'PAS_138',
        origen: 'SDI',
        etiqueta: 'Caudal de aguas servidas',
        tipo: 'numero',
        unidad: 'm3/día',
        seccionDdp: null,
        pas: '138',
        obligatorio: false,
        descripcion: 'Caudal medio diario.',
        ayuda: null,
      },
    ],
  },
  estructura: { version: 'prueba', secciones: [] },
  regiones: [
    { nombre: 'Región del Biobío', codigoSeia: '8' },
    { nombre: 'Región de Ñuble', codigoSeia: '16' },
  ],
};

/** Respuesta de la API con la versión indicada del proyecto 7. */
export function proyectoGuardado(version: number, cambios: Partial<ProyectoSdi> = {}): ProyectoSdi {
  return {
    proyectoId: 7,
    version,
    motivoCambio: version === 1 ? 'CREACION' : 'ANTECEDENTES_FALTANTES',
    creadoPor: 'consultor1',
    creadoEn: '2026-12-04T10:00:00Z',
    nombre: 'Línea de prueba',
    tipoIngreso: 'DIA',
    tipologia: { literal: 'b', descripcion: null },
    regiones: ['Región del Biobío'],
    comunas: ['Concepción'],
    pasActivos: [],
    campos: [
      {
        codigo: 'nombre_proyecto',
        seccionDdp: '1.3.1',
        estado: 'DISPONIBLE',
        valor: 'Línea de prueba',
        unidad: null,
      },
    ],
    ...cambios,
  };
}

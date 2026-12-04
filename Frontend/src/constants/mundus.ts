import type { EstadoCampo, MotivoCambio, MotivoEdicion } from '../types/mundus';

/** Los 4 motivos de revisión que dio Mundus (D5); la v1 siempre es CREACION (D20). */
export const MOTIVOS_EDICION: { valor: MotivoEdicion; etiqueta: string; ayuda: string }[] = [
  {
    valor: 'CAMBIO_PROYECTO',
    etiqueta: 'Cambio en el proyecto',
    ayuda: 'El titular modificó obras, plazos o características.',
  },
  {
    valor: 'ANTECEDENTES_FALTANTES',
    etiqueta: 'Antecedentes faltantes',
    ayuda: 'Llegó información que estaba pendiente.',
  },
  {
    valor: 'REVISION_CLIENTE',
    etiqueta: 'Revisión del cliente',
    ayuda: 'El cliente revisó y pidió cambios.',
  },
  {
    valor: 'LEVANTAMIENTO_COMENTARIOS',
    etiqueta: 'Levantamiento de comentarios',
    ayuda: 'Respuesta a observaciones de la autoridad o de revisores.',
  },
];

export const ETIQUETA_MOTIVO: Record<MotivoCambio, string> = {
  CREACION: 'Creación',
  ...Object.fromEntries(MOTIVOS_EDICION.map((m) => [m.valor, m.etiqueta])),
} as Record<MotivoCambio, string>;

export const ESTADOS: { valor: EstadoCampo; etiqueta: string }[] = [
  { valor: 'DISPONIBLE', etiqueta: 'Disponible' },
  { valor: 'PENDIENTE', etiqueta: 'Pendiente' },
  { valor: 'NO_APLICA', etiqueta: 'No aplica' },
];

/** Títulos cortos de los PAS con requisitos en el catálogo SDI. */
export const PAS_TITULOS: Record<string, string> = {
  '138': 'Aguas servidas',
  '140': 'Manejo de residuos',
  '142': 'Residuos peligrosos',
  '160': 'Construcción en zona rural',
};

export const RESPONSABLE_POR_DEFECTO = 'Titular';

import type {
  BloqueCatalogo,
  CampoCatalogo,
  CampoSdi,
  CatalogoRespuesta,
  ErrorCampo,
  EstadoCampo,
  MotivoEdicion,
  ProyectoSdi,
  TipoIngreso,
} from '../types/mundus';

/** Estado editable de un campo. estado null = el consultor aún no lo responde (no se envía). */
export interface CampoBorrador {
  estado: EstadoCampo | null;
  valor: string;
  responsable: string;
  fechaEntrega: string;
  observacion: string;
}

export interface Borrador {
  nombre: string;
  tipoIngreso: TipoIngreso;
  literal: string;
  descripcionTipologia: string;
  regiones: string[];
  comunas: string[];
  pasActivos: string[];
  creadoPor: string;
  campos: Record<string, CampoBorrador>;
}

const campoVacio = (): CampoBorrador => ({
  estado: null,
  valor: '',
  responsable: '',
  fechaEntrega: '',
  observacion: '',
});

export function borradorVacio(catalogo: CatalogoRespuesta, creadoPor = ''): Borrador {
  return {
    nombre: '',
    tipoIngreso: 'DIA',
    literal: '',
    descripcionTipologia: '',
    regiones: [],
    comunas: [],
    pasActivos: [],
    creadoPor,
    campos: Object.fromEntries(catalogo.catalogo.campos.map((c) => [c.codigo, campoVacio()])),
  };
}

export function borradorDesde(p: ProyectoSdi, catalogo: CatalogoRespuesta): Borrador {
  const base = borradorVacio(catalogo, p.creadoPor ?? '');
  for (const c of p.campos) {
    base.campos[c.codigo] = {
      estado: c.estado,
      valor: c.valor ?? '',
      responsable: c.responsable ?? '',
      fechaEntrega: c.fechaEntrega ?? '',
      observacion: c.observacion ?? '',
    };
  }
  return {
    ...base,
    nombre: p.nombre ?? '',
    tipoIngreso: p.tipoIngreso ?? 'DIA',
    literal: p.tipologia?.literal ?? '',
    descripcionTipologia: p.tipologia?.descripcion ?? '',
    regiones: [...(p.regiones ?? [])],
    comunas: [...(p.comunas ?? [])],
    pasActivos: [...(p.pasActivos ?? [])],
  };
}

/** Un campo de PAS solo se muestra y se envía si su PAS está activo. */
export function campoVisible(c: CampoCatalogo, pasActivos: string[]) {
  return c.pas === null || pasActivos.includes(c.pas);
}

export function bloquesVisibles(catalogo: CatalogoRespuesta, pasActivos: string[]) {
  return [...catalogo.catalogo.bloques]
    .sort((a, b) => a.orden - b.orden)
    .filter((b) => b.pas === null || pasActivos.includes(b.pas));
}

export function camposDeBloque(catalogo: CatalogoRespuesta, bloque: BloqueCatalogo) {
  return catalogo.catalogo.campos.filter((c) => c.bloque === bloque.codigo);
}

export function contarDisponibles(campos: CampoCatalogo[], borrador: Borrador) {
  return {
    disponibles: campos.filter((c) => borrador.campos[c.codigo]?.estado === 'DISPONIBLE').length,
    respondidos: campos.filter((c) => borrador.campos[c.codigo]?.estado).length,
    total: campos.length,
  };
}

const textoONulo = (texto: string) => (texto.trim() ? texto.trim() : null);

/** Convierte el borrador en el C2 que espera la API. motivo solo se envía al editar (PUT). */
export function aProyecto(
  borrador: Borrador,
  catalogo: CatalogoRespuesta,
  motivo?: MotivoEdicion,
): ProyectoSdi {
  const campos: CampoSdi[] = [];
  for (const def of catalogo.catalogo.campos) {
    const c = borrador.campos[def.codigo];
    if (!c?.estado || !campoVisible(def, borrador.pasActivos)) continue;
    campos.push({
      codigo: def.codigo,
      seccionDdp: def.seccionDdp,
      estado: c.estado,
      valor: c.estado === 'DISPONIBLE' ? textoONulo(c.valor) : null,
      unidad: def.unidad,
      responsable: c.estado === 'PENDIENTE' ? textoONulo(c.responsable) : null,
      fechaEntrega: c.estado === 'PENDIENTE' ? textoONulo(c.fechaEntrega) : null,
      observacion: textoONulo(c.observacion),
    });
  }
  return {
    proyectoId: null,
    version: null,
    motivoCambio: motivo ?? null,
    creadoPor: textoONulo(borrador.creadoPor),
    creadoEn: null,
    nombre: borrador.nombre.trim(),
    tipoIngreso: borrador.tipoIngreso,
    tipologia: {
      literal: borrador.literal.trim().toLowerCase(),
      descripcion: textoONulo(borrador.descripcionTipologia),
    },
    regiones: borrador.regiones,
    comunas: borrador.comunas,
    pasActivos: borrador.pasActivos,
    campos,
  };
}

/**
 * Validación mínima del encabezado antes de enviar (la misma que hace Bean Validation en la API),
 * para mostrar el error junto al campo en vez de un 400 genérico. El resto lo valida la API.
 */
export function validarEncabezado(borrador: Borrador): ErrorCampo[] {
  const errores: ErrorCampo[] = [];
  if (!borrador.nombre.trim()) errores.push({ campo: 'nombre', mensaje: 'es obligatorio' });
  if (!borrador.literal.trim())
    errores.push({ campo: 'tipologia.literal', mensaje: 'indica el literal del art. 3 (ej. "b")' });
  if (!borrador.regiones.length)
    errores.push({ campo: 'regiones', mensaje: 'selecciona al menos una región' });
  if (!borrador.comunas.length)
    errores.push({ campo: 'comunas', mensaje: 'agrega al menos una comuna' });
  return errores;
}

/** Agrupa los errores por código de campo: "vida_util.responsable" → "vida_util". */
export function erroresPorCampo(errores: ErrorCampo[]) {
  const mapa = new Map<string, ErrorCampo[]>();
  for (const e of errores) {
    const raiz =
      e.campo.includes('.') && !e.campo.startsWith('tipologia.') ? e.campo.split('.')[0] : e.campo;
    mapa.set(raiz, [...(mapa.get(raiz) ?? []), e]);
  }
  return mapa;
}

/** Campo SDI que repite el nombre del encabezado (DdP 1.3.1). */
export const CAMPO_NOMBRE = 'nombre_proyecto';

/**
 * Mantiene sincronizados el nombre del encabezado y el campo SDI nombre_proyecto, sin cambiar la
 * API: al editar el encabezado se copia al campo (si está sin responder o Disponible), y al editar
 * el campo Disponible se copia al encabezado. Si el campo está Pendiente o No aplica, no se toca.
 */
export function sincronizarNombre(borrador: Borrador, origen: 'encabezado' | 'campo'): Borrador {
  const campo = borrador.campos[CAMPO_NOMBRE];
  if (!campo) return borrador;
  if (origen === 'campo') {
    return campo.estado === 'DISPONIBLE' ? { ...borrador, nombre: campo.valor } : borrador;
  }
  if (campo.estado !== null && campo.estado !== 'DISPONIBLE') return borrador;
  const vacio = !borrador.nombre.trim();
  return {
    ...borrador,
    campos: {
      ...borrador.campos,
      [CAMPO_NOMBRE]: {
        ...campo,
        estado: vacio && campo.estado === null ? null : 'DISPONIBLE',
        valor: borrador.nombre,
      },
    },
  };
}

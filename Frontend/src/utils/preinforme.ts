import type { EstadoSeccion, Preinforme, SeccionGenerada } from '../types/preinforme';

export const ETIQUETA_ESTADO: Record<EstadoSeccion, string> = {
  RESPALDADA: 'Respaldada',
  PARCIAL: 'Parcial',
  SIN_INFORMACION: 'Sin información',
};

/** Párrafos del texto, separados por línea en blanco (la numeración de C4 parte en 1). */
export function dividirParrafos(texto: string): string[] {
  return texto
    .split(/\n\s*\n/)
    .map((p) => p.trim())
    .filter(Boolean);
}

export interface Segmento {
  texto: string;
  pendiente: boolean;
}

/** Separa las marcas [PENDIENTE: ...] para destacarlas en pantalla. */
export function segmentarPendientes(parrafo: string): Segmento[] {
  return parrafo
    .split(/(\[PENDIENTE[^\]]*\])/g)
    .filter(Boolean)
    .map((texto) => ({ texto, pendiente: /^\[PENDIENTE[^\]]*\]$/.test(texto) }));
}

export interface ResumenPreinforme {
  porEstado: Record<EstadoSeccion, number>;
  faltantes: number;
  tokensEntrada: number;
  tokensSalida: number;
  latenciaPromedioMs: number;
  modelos: string[];
  seccionesConRespaldo: number;
}

export function resumir(secciones: SeccionGenerada[]): ResumenPreinforme {
  const porEstado: Record<EstadoSeccion, number> = {
    RESPALDADA: 0,
    PARCIAL: 0,
    SIN_INFORMACION: 0,
  };
  let tokensEntrada = 0;
  let tokensSalida = 0;
  let latencia = 0;
  let conRespaldo = 0;
  let faltantes = 0;
  const modelos = new Set<string>();
  for (const s of secciones) {
    porEstado[s.estado] = (porEstado[s.estado] ?? 0) + 1;
    faltantes += s.faltantes.length;
    const m = s.metadatos;
    tokensEntrada += m.tokensEntrada;
    tokensSalida += m.tokensSalida;
    latencia += m.latenciaMs;
    if (m.usoRespaldo) conRespaldo++;
    if (m.modelo) modelos.add(m.modelo);
  }
  return {
    porEstado,
    faltantes,
    tokensEntrada,
    tokensSalida,
    latenciaPromedioMs: secciones.length ? Math.round(latencia / secciones.length) : 0,
    modelos: [...modelos].sort(),
    seccionesConRespaldo: conRespaldo,
  };
}

export function porcentajeAvance(
  p: Pick<Preinforme, 'seccionesListas' | 'seccionesTotal'>,
): number {
  if (!p.seccionesTotal) return 0;
  return Math.min(100, Math.round((p.seccionesListas / p.seccionesTotal) * 100));
}

/** Orden de C1: 1.2 antes que 1.10. */
export function compararCodigo(a: string, b: string): number {
  const pa = a.split('.').map(Number);
  const pb = b.split('.').map(Number);
  for (let i = 0; i < Math.max(pa.length, pb.length); i++) {
    const d = (pa[i] ?? -1) - (pb[i] ?? -1);
    if (d !== 0) return d;
  }
  return 0;
}

/** Los fragmentoId son SHA-256 (D17): en pantalla se muestra el inicio. */
export function idCorto(fragmentoId: string): string {
  return fragmentoId.length > 10 ? fragmentoId.slice(0, 8) : fragmentoId;
}

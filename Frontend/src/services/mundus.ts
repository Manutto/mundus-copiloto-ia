import { routes } from './routes';
import type {
  CatalogoRespuesta,
  CampoSdi,
  ErrorCampo,
  ProblemDetail,
  ProyectoResumen,
  ProyectoSdi,
  VersionResumen,
} from '../types/mundus';

export interface FilaSdi {
  seccion: string;
  dato: string;
  observacion: string | null;
  responsable: string | null;
  plazo: string;
  decision: string;
  origen?: 'FORMULARIO' | 'SUGERENCIA' | 'ERROR_GENERACION' | 'REVISION_DOCUMENTADA';
  fuentes?: { tipo: string; titulo: string; url: string }[];
}

export interface Preinforme {
  id: number;
  estado: string;
  seccionesTotal: number;
  seccionesListas: number;
  secciones: { codigo: string; titulo: string; texto: string | null }[];
  sdi: FilaSdi[];
}

/**
 * Error de la API Mundus con el ProblemDetail completo. A diferencia de api() (services/http.ts),
 * conserva la lista "errores" para mostrar cada error junto a su campo.
 */
export class ErrorMundus extends Error {
  constructor(
    public status: number,
    message: string,
    public problema?: ProblemDetail,
  ) {
    super(message);
    this.name = 'ErrorMundus';
  }

  get errores(): ErrorCampo[] {
    return this.problema?.errores ?? [];
  }
}

async function pedir<T>(path: string, init?: RequestInit): Promise<T> {
  let response: Response;
  try {
    response = await fetch(path, {
      ...init,
      headers: {
        Accept: 'application/json',
        ...(typeof init?.body === 'string' ? { 'Content-Type': 'application/json' } : {}),
        ...init?.headers,
      },
    });
  } catch (error) {
    if (init?.signal?.aborted) throw error;
    throw new Error(
      'No se pudo conectar con el servidor. Comprueba que los servicios estén iniciados.',
      { cause: error },
    );
  }
  if (!response.ok) {
    let problema: ProblemDetail | undefined;
    try {
      problema = (await response.json()) as ProblemDetail;
    } catch {
      /* respuesta sin cuerpo JSON */
    }
    throw new ErrorMundus(
      response.status,
      problema?.detail || problema?.title || `HTTP ${response.status}`,
      problema,
    );
  }
  return response.json() as Promise<T>;
}

export const mundusApi = {
  importarSdi: (archivo: File) => {
    const cuerpo = new FormData();
    cuerpo.set('archivo', archivo);
    return pedir<CampoSdi[]>(routes.mundusImportarSdi, { method: 'POST', body: cuerpo });
  },
  generarPreinforme: (id: number) =>
    pedir<Preinforme>(routes.mundusPreinformes(id), { method: 'POST' }),
  preinforme: (id: number, signal: AbortSignal) =>
    pedir<Preinforme>(routes.mundusPreinforme(id), { signal }),
  catalogo: (signal?: AbortSignal) => pedir<CatalogoRespuesta>(routes.mundusCatalogo, { signal }),
  listar: (signal?: AbortSignal) => pedir<ProyectoResumen[]>(routes.mundusProyectos, { signal }),
  vigente: (id: number, signal?: AbortSignal) =>
    pedir<ProyectoSdi>(routes.mundusProyecto(id), { signal }),
  versiones: (id: number, signal?: AbortSignal) =>
    pedir<VersionResumen[]>(routes.mundusVersiones(id), { signal }),
  version: (id: number, version: number, signal?: AbortSignal) =>
    pedir<ProyectoSdi>(routes.mundusVersion(id, version), { signal }),
  crear: (proyecto: ProyectoSdi) =>
    pedir<ProyectoSdi>(routes.mundusProyectos, { method: 'POST', body: JSON.stringify(proyecto) }),
  editar: (id: number, proyecto: ProyectoSdi) =>
    pedir<ProyectoSdi>(routes.mundusProyecto(id), {
      method: 'PUT',
      body: JSON.stringify(proyecto),
    }),
};

/** El backend marca los rechazos del SanitizadorEntrada con "inyección" en el mensaje (B04). */
export function esInyeccion(error: ErrorCampo) {
  return error.mensaje.toLocaleLowerCase('es-CL').includes('inyección');
}

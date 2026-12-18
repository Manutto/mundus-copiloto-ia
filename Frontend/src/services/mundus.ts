import { routes } from './routes';
import type {
  CatalogoRespuesta,
  ErrorCampo,
  ProblemDetail,
  ProyectoResumen,
  ProyectoSdi,
  VersionResumen,
} from '../types/mundus';
import type { Preinforme } from '../types/preinforme';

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
        ...(init?.body ? { 'Content-Type': 'application/json' } : {}),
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

/** Pre-informe (B10): generar responde de inmediato con estado GENERANDO; el avance se consulta. */
export const preinformeApi = {
  generar: (proyectoId: number) =>
    pedir<Preinforme>(routes.mundusPreinformes(proyectoId), { method: 'POST' }),
  obtener: (id: number, signal?: AbortSignal) =>
    pedir<Preinforme>(routes.mundusPreinforme(id), { signal }),
  urlWord: (id: number) => routes.mundusPreinformeDocx(id),
  urlExcel: (id: number) => routes.mundusPreinformeExcel(id),
};

/** El backend marca los rechazos del SanitizadorEntrada con "inyección" en el mensaje (B04). */
export function esInyeccion(error: ErrorCampo) {
  return error.mensaje.toLocaleLowerCase('es-CL').includes('inyección');
}

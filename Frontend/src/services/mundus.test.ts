import { afterEach, describe, expect, it, vi } from 'vitest';
import { ErrorMundus, esInyeccion, mundusApi, preinformeApi } from './mundus';
import { proyectoGuardado } from '../test/catalogo';

function respuestaJson(cuerpo: unknown, status = 200) {
  return new Response(JSON.stringify(cuerpo), {
    status,
    headers: { 'Content-Type': 'application/json' },
  });
}

function simularFetch(respuesta: Response) {
  const fetchFalso = vi.fn<typeof fetch>(() => Promise.resolve(respuesta));
  vi.stubGlobal('fetch', fetchFalso);
  return fetchFalso;
}

/** fetch rechazado (red caída o petición cancelada). DOMException no hereda de Error en Node. */
function simularFalloFetch(motivo: unknown) {
  vi.stubGlobal(
    'fetch',
    vi.fn<typeof fetch>(() => Promise.reject(motivo)),
  );
}

afterEach(() => {
  vi.unstubAllGlobals();
});

describe('mundusApi', () => {
  it('lista los proyectos con GET y Accept JSON, sin Content-Type', async () => {
    const fetchFalso = simularFetch(respuestaJson([{ proyectoId: 7 }]));

    await expect(mundusApi.listar()).resolves.toEqual([{ proyectoId: 7 }]);

    const [ruta, init] = fetchFalso.mock.calls[0];
    expect(ruta).toBe('/api/mundus/proyectos');
    expect(init?.method).toBeUndefined();
    expect(init?.headers).toEqual({ Accept: 'application/json' });
  });

  it('crea con POST y envía el C2 como JSON', async () => {
    const proyecto = proyectoGuardado(1);
    const fetchFalso = simularFetch(respuestaJson(proyecto, 201));

    await mundusApi.crear(proyecto);

    const [ruta, init] = fetchFalso.mock.calls[0];
    expect(ruta).toBe('/api/mundus/proyectos');
    expect(init?.method).toBe('POST');
    expect(init?.headers).toMatchObject({ 'Content-Type': 'application/json' });
    expect(JSON.parse(init?.body as string)).toEqual(proyecto);
  });

  it('edita con PUT en la ruta del proyecto', async () => {
    const fetchFalso = simularFetch(respuestaJson(proyectoGuardado(2)));

    const guardado = await mundusApi.editar(7, proyectoGuardado(2));

    expect(guardado.version).toBe(2);
    expect(fetchFalso.mock.calls[0][0]).toBe('/api/mundus/proyectos/7');
    expect(fetchFalso.mock.calls[0][1]?.method).toBe('PUT');
  });

  it('pide una versión concreta en su ruta', async () => {
    const fetchFalso = simularFetch(respuestaJson(proyectoGuardado(3)));

    await mundusApi.version(7, 3);

    expect(fetchFalso.mock.calls[0][0]).toBe('/api/mundus/proyectos/7/versiones/3');
  });

  it('convierte un 400 en ErrorMundus y conserva los errores por campo', async () => {
    simularFetch(
      respuestaJson(
        {
          status: 400,
          title: 'Bad Request',
          detail: 'El proyecto tiene 1 error',
          errores: [{ campo: 'vida_util.valor', mensaje: 'debe ser un número' }],
        },
        400,
      ),
    );

    const error = await mundusApi.crear(proyectoGuardado(1)).catch((e: unknown) => e);

    expect(error).toBeInstanceOf(ErrorMundus);
    const errorMundus = error as ErrorMundus;
    expect(errorMundus.status).toBe(400);
    expect(errorMundus.message).toBe('El proyecto tiene 1 error');
    expect(errorMundus.errores).toEqual([
      { campo: 'vida_util.valor', mensaje: 'debe ser un número' },
    ]);
  });

  it('usa el código HTTP como mensaje si la respuesta de error no trae JSON', async () => {
    simularFetch(new Response('falla interna', { status: 500 }));

    const error = (await mundusApi.listar().catch((e: unknown) => e)) as ErrorMundus;

    expect(error).toBeInstanceOf(ErrorMundus);
    expect(error.message).toBe('HTTP 500');
    expect(error.errores).toEqual([]);
  });

  it('traduce un fallo de red a un mensaje claro y conserva la causa', async () => {
    const causa = new TypeError('Failed to fetch');
    simularFalloFetch(causa);

    const error = (await mundusApi.listar().catch((e: unknown) => e)) as Error;

    expect(error).not.toBeInstanceOf(ErrorMundus);
    expect(error.message).toMatch(/No se pudo conectar con el servidor/);
    expect(error.cause).toBe(causa);
  });

  it('si la petición se cancela, relanza el error original', async () => {
    const controller = new AbortController();
    controller.abort();
    const cancelacion = new DOMException('Aborted', 'AbortError');
    simularFalloFetch(cancelacion);

    await expect(mundusApi.listar(controller.signal)).rejects.toBe(cancelacion);
  });
});

describe('esInyeccion', () => {
  it('reconoce el rechazo del SanitizadorEntrada sin importar mayúsculas', () => {
    expect(esInyeccion({ campo: 'nombre', mensaje: 'Posible Inyección de instrucciones' })).toBe(
      true,
    );
  });

  it('no confunde otros errores con una inyección', () => {
    expect(esInyeccion({ campo: 'nombre', mensaje: 'es obligatorio' })).toBe(false);
  });
});

describe('preinformeApi', () => {
  it('genera con POST en la ruta del proyecto y consulta con GET', async () => {
    const fetchFalso = simularFetch(respuestaJson({ id: 5, estado: 'GENERANDO' }, 202));

    await expect(preinformeApi.generar(29)).resolves.toMatchObject({ id: 5 });
    const [ruta, init] = fetchFalso.mock.calls[0];
    expect(ruta).toBe('/api/mundus/proyectos/29/preinformes');
    expect(init?.method).toBe('POST');

    simularFetch(respuestaJson({ id: 5, estado: 'COMPLETO' }));
    await expect(preinformeApi.obtener(5)).resolves.toMatchObject({ estado: 'COMPLETO' });
  });

  it('entrega las URL de descarga de Word y Excel', () => {
    expect(preinformeApi.urlWord(5)).toBe('/api/mundus/preinformes/5/docx');
    expect(preinformeApi.urlExcel(5)).toBe('/api/mundus/preinformes/5/faltantes.xlsx');
  });
});

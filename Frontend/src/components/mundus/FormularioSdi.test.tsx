import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import FormularioSdi from './FormularioSdi';
import { MENSAJE_INYECCION } from './CampoSdi';
import { ErrorMundus, mundusApi } from '../../services/mundus';
import { CATALOGO_PRUEBA, proyectoGuardado } from '../../test/catalogo';
import type { ProyectoSdi } from '../../types/mundus';

function dibujar(proyectoInicial: number | null = null) {
  const onVolver = vi.fn();
  render(
    <FormularioSdi
      catalogo={CATALOGO_PRUEBA}
      proyectoInicial={proyectoInicial}
      onVolver={onVolver}
    />,
  );
  return { usuario: userEvent.setup(), onVolver };
}

async function completarEncabezado(usuario: ReturnType<typeof userEvent.setup>) {
  await usuario.click(screen.getByRole('button', { name: 'Completar sin Excel' }));
  await usuario.type(screen.getByLabelText(/Nombre del proyecto \*/), 'Línea de prueba');
  await usuario.type(screen.getByLabelText(/Tipología \(literal art. 3\)/), 'B');
  await usuario.selectOptions(screen.getByLabelText(/Regiones/), 'Región del Biobío');
  await usuario.type(screen.getByRole('textbox', { name: 'Agregar comuna' }), 'Concepción{Enter}');
}

afterEach(() => vi.restoreAllMocks());

beforeEach(() => {
  vi.spyOn(mundusApi, 'versiones').mockResolvedValue([
    {
      version: 1,
      motivoCambio: 'CREACION',
      creadoPor: 'consultor1',
      creadoEn: '2026-12-04T10:00:00Z',
    },
  ]);
});

describe('FormularioSdi: proyecto nuevo', () => {
  it('no llama a la API si faltan los datos generales y muestra cada error', async () => {
    const crear = vi.spyOn(mundusApi, 'crear');
    const { usuario } = dibujar();

    await usuario.click(screen.getByRole('button', { name: 'Completar sin Excel' }));
    await usuario.click(screen.getByRole('button', { name: 'Guardar versión 1' }));

    expect(crear).not.toHaveBeenCalled();
    expect(screen.getByText('Completa los datos generales del proyecto.')).toBeInTheDocument();
    expect(screen.getAllByText('es obligatorio').length).toBeGreaterThan(0);
    expect(screen.getAllByText('selecciona al menos una región').length).toBeGreaterThan(0);
    expect(screen.getAllByText('agrega al menos una comuna').length).toBeGreaterThan(0);
  });

  it('guarda la versión 1 con POST, sincroniza el nombre y solo envía campos respondidos', async () => {
    const crear = vi.spyOn(mundusApi, 'crear').mockResolvedValue(proyectoGuardado(1));
    const { usuario } = dibujar();

    await completarEncabezado(usuario);
    await usuario.click(screen.getByRole('button', { name: 'Guardar versión 1' }));

    expect(crear).toHaveBeenCalledTimes(1);
    const enviado = crear.mock.calls[0][0];
    expect(enviado).toMatchObject({
      nombre: 'Línea de prueba',
      motivoCambio: null,
      tipologia: { literal: 'b', descripcion: null },
      regiones: ['Región del Biobío'],
      comunas: ['Concepción'],
    });
    // El campo SDI nombre_proyecto copia el nombre del encabezado; vida_util no se respondió.
    expect(enviado.campos).toEqual([
      expect.objectContaining({
        codigo: 'nombre_proyecto',
        estado: 'DISPONIBLE',
        valor: 'Línea de prueba',
      }),
    ]);
    expect(await screen.findByText('Versión 1 guardada (Creación).')).toBeInTheDocument();
    expect(mundusApi.versiones).toHaveBeenCalledWith(7, undefined);
    expect(screen.getByRole('button', { name: 'Guardar versión 2' })).toBeInTheDocument();
  });

  it('muestra el aviso de inyección y no guarda si el sanitizador rechaza el texto', async () => {
    vi.spyOn(mundusApi, 'crear').mockRejectedValue(
      new ErrorMundus(400, 'Solicitud inválida', {
        status: 400,
        errores: [{ campo: 'nombre', mensaje: 'posible inyección de instrucciones' }],
      }),
    );
    const { usuario } = dibujar();

    await completarEncabezado(usuario);
    await usuario.click(screen.getByRole('button', { name: 'Guardar versión 1' }));

    expect(
      await screen.findByText(`${MENSAJE_INYECCION} No se guardó la versión.`),
    ).toBeInTheDocument();
    expect(screen.queryByText(/guardada/)).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Guardar versión 1' })).toBeEnabled();
  });

  it('carga una matriz y mantiene visibles los campos que requieren atención', async () => {
    const fetcher = vi.spyOn(globalThis, 'fetch');
    const campos = [
      { codigo: 'nombre_proyecto', estado: 'DISPONIBLE', valor: 'Proyecto de prueba' },
      { codigo: 'vida_util', estado: 'PENDIENTE', observacion: 'Confirmar duración' },
    ];
    fetcher.mockResolvedValueOnce(new Response(JSON.stringify(campos)));
    const { usuario } = dibujar();
    const excel = new File(['matriz'], 'matriz.xlsx', {
      type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
    });
    await usuario.upload(screen.getByLabelText('Importar matriz SDI'), excel);
    expect(await screen.findByRole('heading', { name: 'Proyecto de prueba' })).toBeInTheDocument();
    expect(screen.getByText('Vida útil')).toBeInTheDocument();
    expect(screen.queryByText('Nombre del proyecto (SDI)')).not.toBeInTheDocument();
    expect(fetcher.mock.calls[0][0]).toBe('/api/mundus/proyectos/importar-sdi');
    expect(fetcher.mock.calls[0][1]?.body).toBeInstanceOf(FormData);

    await usuario.click(screen.getByRole('button', { name: 'Ver SDI completa' }));
    expect(screen.getByText('Nombre del proyecto (SDI)')).toBeInTheDocument();
    await usuario.click(screen.getByRole('button', { name: 'Ver solo por completar' }));
    expect(screen.queryByText('Nombre del proyecto (SDI)')).not.toBeInTheDocument();
  });

  it('mantiene disponible la carga tras un rechazo del Excel', async () => {
    vi.spyOn(mundusApi, 'importarSdi').mockRejectedValue(new Error('La matriz está incompleta'));
    const { usuario } = dibujar();
    await usuario.upload(screen.getByLabelText('Importar matriz SDI'), new File(['x'], 'mal.xlsx'));
    expect(await screen.findByText('La matriz está incompleta')).toBeInTheDocument();
    expect(screen.getByLabelText('Importar matriz SDI')).toBeEnabled();
    expect(screen.queryByRole('button', { name: 'Guardar versión 1' })).not.toBeInTheDocument();
  });
  it('muestra los campos opcionales de un PAS activo en la SDI completa', async () => {
    const { usuario } = dibujar();
    expect(screen.queryByRole('button', { name: /PAS 138/ })).not.toBeInTheDocument();

    await usuario.click(screen.getByRole('button', { name: 'Completar sin Excel' }));
    await usuario.click(screen.getByText('Permisos ambientales sectoriales (PAS)'));
    await usuario.click(screen.getByRole('checkbox', { name: /PAS 138/ }));
    expect(screen.queryByRole('button', { name: /PAS 138/ })).not.toBeInTheDocument();

    await usuario.click(screen.getByRole('button', { name: 'Ver SDI completa' }));

    expect(screen.getByRole('button', { name: /PAS 138/ })).toBeInTheDocument();
  });
});

describe('FormularioSdi: proyecto existente', () => {
  it('carga la versión vigente y pide el motivo antes de guardar con PUT', async () => {
    vi.spyOn(mundusApi, 'vigente').mockResolvedValue(proyectoGuardado(1));
    const editar = vi
      .spyOn(mundusApi, 'editar')
      .mockImplementation((_id: number, p: ProyectoSdi) =>
        Promise.resolve({ ...proyectoGuardado(2), motivoCambio: p.motivoCambio }),
      );
    const { usuario } = dibujar(7);

    expect(await screen.findByRole('heading', { name: 'Línea de prueba' })).toBeInTheDocument();
    await usuario.click(screen.getByRole('button', { name: 'Guardar versión 2' }));

    const modal = screen.getByRole('dialog', { name: 'Guardar como versión 2' });
    const confirmar = within(modal).getByRole('button', { name: 'Guardar versión 2' });
    expect(confirmar).toBeDisabled();
    expect(editar).not.toHaveBeenCalled();

    await usuario.click(within(modal).getByRole('radio', { name: /Antecedentes faltantes/ }));
    await usuario.click(confirmar);

    expect(editar).toHaveBeenCalledTimes(1);
    expect(editar.mock.calls[0][0]).toBe(7);
    expect(editar.mock.calls[0][1].motivoCambio).toBe('ANTECEDENTES_FALTANTES');
    expect(
      await screen.findByText('Versión 2 guardada (Antecedentes faltantes).'),
    ).toBeInTheDocument();
  });

  it('consulta el avance y permite revisar y descargar ambos resultados', async () => {
    vi.spyOn(mundusApi, 'vigente').mockResolvedValue(proyectoGuardado(1));
    const secciones = [{ codigo: '1.3.1', titulo: 'Nombre', texto: 'Redacción del proyecto' }];
    const sdi = [
      {
        seccion: '1.5.1',
        dato: 'Cruce de cauce',
        observacion: 'Confirmar con planos',
        origen: 'REVISION_DOCUMENTADA',
        responsable: 'Consultor',
        plazo: '2027-01-15',
        decision: 'Revisar obras',
        fuentes: [{ tipo: 'Guía PAS', titulo: 'Guía oficial', url: 'https://www.sea.gob.cl/' }],
      },
      {
        seccion: '1.6.1',
        dato: 'Obras',
        observacion: null,
        origen: 'ERROR_GENERACION',
        responsable: null,
        plazo: '',
        decision: 'Reintentar',
      },
      {
        seccion: '1.4.1',
        dato: 'Fecha de inicio',
        observacion: null,
        origen: 'SUGERENCIA',
        responsable: 'Profesional',
        plazo: '',
        decision: 'Revisar el cronograma',
      },
    ];
    const fetcher = vi.spyOn(globalThis, 'fetch');
    fetcher.mockResolvedValueOnce(
      new Response(
        JSON.stringify({
          id: 44,
          estado: 'PROCESANDO',
          seccionesTotal: 1,
          seccionesListas: 0,
          secciones: [],
          sdi: [],
        }),
      ),
    );
    fetcher.mockResolvedValueOnce(
      new Response(
        JSON.stringify({
          id: 44,
          estado: 'COMPLETO',
          seccionesTotal: 1,
          seccionesListas: 1,
          secciones,
          sdi,
        }),
      ),
    );
    const { usuario } = dibujar(7);
    await screen.findByRole('heading', { name: 'Línea de prueba' });
    await usuario.click(screen.getByRole('button', { name: 'Generar preinforme' }));
    expect(await screen.findByText('0 de 1 secciones procesadas.')).toBeInTheDocument();
    expect(
      await screen.findByText(/Preinforme con observaciones/, {}, { timeout: 4000 }),
    ).toBeInTheDocument();

    await usuario.click(screen.getByRole('button', { name: /Preinforme.*Word/ }));
    expect(screen.getByText('Redacción del proyecto')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Descargar Word' })).toHaveAttribute(
      'href',
      '/api/mundus/preinformes/44/docx',
    );
    await usuario.click(screen.getByRole('button', { name: /SDI de faltantes.*Excel/ }));
    expect(screen.queryByText('Redacción del proyecto')).not.toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Guía oficial' })).toHaveAttribute(
      'href',
      'https://www.sea.gob.cl/',
    );
    expect(screen.getByText('Por asignar')).toBeInTheDocument();
    expect(screen.getByText('Responsable sugerido')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Descargar SDI' })).toHaveAttribute(
      'href',
      '/api/mundus/preinformes/44/faltantes.xlsx',
    );
    expect(fetcher.mock.calls.map(([url]) => url)).toEqual([
      '/api/mundus/proyectos/7/preinformes',
      '/api/mundus/preinformes/44',
    ]);
  });

  it('informa cuando no se puede iniciar el preinforme', async () => {
    vi.spyOn(mundusApi, 'vigente').mockResolvedValue(proyectoGuardado(1));
    vi.spyOn(mundusApi, 'generarPreinforme').mockRejectedValue(
      new Error('Asistente no disponible'),
    );
    const { usuario } = dibujar(7);
    await screen.findByRole('heading', { name: 'Línea de prueba' });
    await usuario.click(screen.getByRole('button', { name: 'Generar preinforme' }));
    expect(await screen.findByText('Asistente no disponible')).toBeInTheDocument();
  });
  it('si no se puede cargar el proyecto, lo informa en vez de mostrar un formulario vacío', async () => {
    vi.spyOn(mundusApi, 'vigente').mockRejectedValue(
      new ErrorMundus(404, 'Proyecto no encontrado'),
    );
    dibujar(7);

    expect(await screen.findByText('Proyecto no encontrado')).toBeInTheDocument();
  });
});

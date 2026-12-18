import { act, render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import PreinformeView, { INTERVALO_CONSULTA_MS } from './PreinformeView';
import { preinforme, seccion } from '../../test/preinforme';
import type { Preinforme } from '../../types/preinforme';

function json(cuerpo: unknown, status = 200) {
  return new Response(JSON.stringify(cuerpo), {
    status,
    headers: { 'Content-Type': 'application/json' },
  });
}

/** POST devuelve `creado`; cada GET devuelve el siguiente de `consultas` (el último se repite). */
function simularApi(creado: Preinforme, consultas: Preinforme[]) {
  let i = 0;
  const fetchFalso = vi.fn<typeof fetch>((_ruta, init) => {
    if (init?.method === 'POST') return Promise.resolve(json(creado, 202));
    const r = consultas[Math.min(i, consultas.length - 1)];
    i++;
    return Promise.resolve(json(r));
  });
  vi.stubGlobal('fetch', fetchFalso);
  return fetchFalso;
}

const completas = [
  seccion(
    '1.2',
    'PARCIAL',
    { modelo: 'claude-sonnet-5-5', tokensEntrada: 900 },
    1,
    'La línea tendrá [PENDIENTE: largo total] km.',
  ),
  seccion('1.1', 'RESPALDADA', { modelo: 'claude-sonnet-5-5', latenciaMs: 4000 }),
  seccion('1.3', 'SIN_INFORMACION', { modelo: 'qwen2.5:7b', usoRespaldo: true }, 2),
];

beforeEach(() => {
  vi.useFakeTimers({ shouldAdvanceTime: true });
});

afterEach(() => {
  vi.useRealTimers();
  vi.unstubAllGlobals();
});

describe('PreinformeView', () => {
  it('genera, consulta cada 2 s mientras está GENERANDO y muestra el resultado', async () => {
    const usuario = userEvent.setup({ advanceTimers: vi.advanceTimersByTime });
    const fetchFalso = simularApi(preinforme('GENERANDO', [], 3), [
      preinforme('GENERANDO', completas.slice(0, 1), 3),
      preinforme('COMPLETO', completas, 3),
    ]);
    render(<PreinformeView proyectoId={29} nombreProyecto="LAT Biobío" onVolver={() => {}} />);

    expect(screen.getByText(/Aún no hay un pre-informe/)).toBeInTheDocument();
    await usuario.click(screen.getByRole('button', { name: /Generar pre-informe/ }));

    const [rutaPost, initPost] = fetchFalso.mock.calls[0];
    expect(rutaPost).toBe('/api/mundus/proyectos/29/preinformes');
    expect(initPost?.method).toBe('POST');

    expect(await screen.findByText('1 de 3 secciones · 33 %')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Generando/ })).toBeDisabled();
    expect(screen.queryByText(/Descargar Word/)).not.toBeInTheDocument();

    await act(() => vi.advanceTimersByTimeAsync(INTERVALO_CONSULTA_MS));
    expect(await screen.findByText('Pre-informe completo')).toBeInTheDocument();
    expect(fetchFalso.mock.calls[1][0]).toBe('/api/mundus/preinformes/5');

    // Ordenadas por código, con su estado.
    const tarjetas = screen.getAllByRole('article');
    expect(tarjetas.map((t) => t.getAttribute('aria-label'))).toEqual([
      'Sección 1.1',
      'Sección 1.2',
      'Sección 1.3',
    ]);
    expect(within(tarjetas[0]).getByText('Respaldada')).toBeInTheDocument();

    // El [PENDIENTE] se destaca.
    expect(screen.getByText('[PENDIENTE: largo total]').tagName).toBe('MARK');

    // Descargas solo con el pre-informe completo.
    expect(screen.getByText(/Descargar Word/).closest('a')).toHaveAttribute(
      'href',
      '/api/mundus/preinformes/5/docx',
    );
    expect(screen.getByText(/Descargar Excel/).closest('a')).toHaveAttribute(
      'href',
      '/api/mundus/preinformes/5/faltantes.xlsx',
    );

    // Pie con modelo y respaldo.
    expect(screen.getByText('Modelo: claude-sonnet-5-5, qwen2.5:7b')).toBeInTheDocument();
    expect(screen.getByText('Respaldo local: 1 de 3 secciones')).toBeInTheDocument();

    // Deja de consultar al completar.
    const llamadas = fetchFalso.mock.calls.length;
    await act(() => vi.advanceTimersByTimeAsync(INTERVALO_CONSULTA_MS * 3));
    expect(fetchFalso.mock.calls.length).toBe(llamadas);
  });

  it('filtra por estado y muestra la tabla de faltantes', async () => {
    const usuario = userEvent.setup({ advanceTimers: vi.advanceTimersByTime });
    localStorage.setItem('mundus-preinforme-29', '5');
    simularApi(preinforme('COMPLETO', completas), [preinforme('COMPLETO', completas)]);
    render(<PreinformeView proyectoId={29} onVolver={() => {}} />);

    expect(await screen.findByText('Pre-informe completo')).toBeInTheDocument();
    await usuario.selectOptions(screen.getByLabelText('Filtrar por estado'), 'SIN_INFORMACION');
    expect(screen.getAllByRole('article')).toHaveLength(1);

    await usuario.click(screen.getByRole('tab', { name: 'Faltantes (3)' }));
    const filas = screen.getAllByRole('row');
    expect(filas).toHaveLength(4); // encabezado + 3 faltantes
    expect(within(filas[1]).getByText('1.2')).toBeInTheDocument();
  });

  it('muestra las evidencias del RAG por párrafo', async () => {
    const usuario = userEvent.setup({ advanceTimers: vi.advanceTimersByTime });
    localStorage.setItem('mundus-preinforme-29', '5');
    const conEvidencia = {
      ...seccion('1.1', 'RESPALDADA', { evidenciasDescartadas: 1 }),
      texto: 'Primer párrafo.\n\nSegundo párrafo.',
      evidencias: [{ parrafo: 2, fragmentoIds: ['f526b42913823ebd37841895a66cf90c'] }],
    };
    simularApi(preinforme('COMPLETO', [conEvidencia], 1), [
      preinforme('COMPLETO', [conEvidencia], 1),
    ]);
    render(<PreinformeView proyectoId={29} onVolver={() => {}} />);

    expect(await screen.findByText('[2]')).toBeInTheDocument();
    await usuario.click(screen.getByRole('button', { name: /Evidencias \(1\)/ }));
    expect(screen.getByText('f526b429')).toHaveAttribute(
      'title',
      'f526b42913823ebd37841895a66cf90c',
    );
    expect(screen.getByText(/se descartaron 1 evidencia/)).toBeInTheDocument();
  });

  it('muestra el error del servidor al generar', async () => {
    const usuario = userEvent.setup({ advanceTimers: vi.advanceTimersByTime });
    vi.stubGlobal(
      'fetch',
      vi.fn<typeof fetch>(() =>
        Promise.resolve(json({ detail: 'No hay secciones aplicables.' }, 422)),
      ),
    );
    render(<PreinformeView proyectoId={29} onVolver={() => {}} />);

    await usuario.click(screen.getByRole('button', { name: /Generar pre-informe/ }));
    expect(await screen.findByRole('alert')).toHaveTextContent('No hay secciones aplicables.');
  });

  it('olvida un pre-informe recordado que ya no existe', async () => {
    localStorage.setItem('mundus-preinforme-29', '99');
    vi.stubGlobal(
      'fetch',
      vi.fn<typeof fetch>(() =>
        Promise.resolve(json({ detail: 'Pre-informe no encontrado.' }, 404)),
      ),
    );
    render(<PreinformeView proyectoId={29} onVolver={() => {}} />);

    await waitFor(() => expect(localStorage.getItem('mundus-preinforme-29')).toBeNull());
    expect(screen.getByText(/Aún no hay un pre-informe/)).toBeInTheDocument();
  });
});

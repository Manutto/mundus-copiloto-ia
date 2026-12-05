import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import ListaProyectos from './ListaProyectos';
import { mundusApi } from '../../services/mundus';
import type { ProyectoResumen } from '../../types/mundus';

const RESUMEN: ProyectoResumen = {
  proyectoId: 7,
  nombre: 'Línea de prueba',
  tipoIngreso: 'DIA',
  tipologiaLiteral: 'b',
  regiones: ['Región del Biobío', 'Región de Ñuble'],
  versionActual: 3,
  creadoEn: '2026-12-01T10:00:00Z',
  actualizadoEn: '2026-12-04T10:00:00Z',
};

function dibujar() {
  const onNuevo = vi.fn();
  const onAbrir = vi.fn();
  render(<ListaProyectos onNuevo={onNuevo} onAbrir={onAbrir} />);
  return { usuario: userEvent.setup(), onNuevo, onAbrir };
}

describe('ListaProyectos', () => {
  it('lista los proyectos con su versión vigente y abre el elegido', async () => {
    vi.spyOn(mundusApi, 'listar').mockResolvedValue([RESUMEN]);
    const { usuario, onAbrir, onNuevo } = dibujar();

    expect(await screen.findByText('Línea de prueba')).toBeInTheDocument();
    expect(screen.getByText('v3')).toBeInTheDocument();
    expect(screen.getByText('Región del Biobío, Región de Ñuble')).toBeInTheDocument();

    await usuario.click(screen.getByRole('button', { name: /Abrir/ }));
    await usuario.click(screen.getByRole('button', { name: /Nuevo proyecto/ }));

    expect(onAbrir).toHaveBeenCalledWith(7);
    expect(onNuevo).toHaveBeenCalledTimes(1);
  });

  it('indica cuando todavía no hay proyectos', async () => {
    vi.spyOn(mundusApi, 'listar').mockResolvedValue([]);
    dibujar();

    expect(await screen.findByText(/Aún no hay proyectos/)).toBeInTheDocument();
  });

  it('muestra el error de carga y lo limpia al actualizar con éxito', async () => {
    const listar = vi
      .spyOn(mundusApi, 'listar')
      .mockRejectedValueOnce(new Error('No se pudo conectar con el servidor.'))
      .mockResolvedValueOnce([RESUMEN]);
    const { usuario } = dibujar();

    expect(await screen.findByText('No se pudo conectar con el servidor.')).toBeInTheDocument();

    await usuario.click(screen.getByRole('button', { name: /Actualizar/ }));

    expect(await screen.findByText('Línea de prueba')).toBeInTheDocument();
    expect(screen.queryByText('No se pudo conectar con el servidor.')).not.toBeInTheDocument();
    expect(listar).toHaveBeenCalledTimes(2);
  });
});

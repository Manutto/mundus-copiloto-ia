import { describe, expect, it } from 'vitest';
import {
  compararCodigo,
  dividirParrafos,
  idCorto,
  porcentajeAvance,
  resumir,
  segmentarPendientes,
} from './preinforme';
import { seccion } from '../test/preinforme';

describe('utils del pre-informe', () => {
  it('divide el texto en párrafos por línea en blanco y descarta los vacíos', () => {
    expect(dividirParrafos('Uno.\n\nDos.\n   \nTres.\n\n\n')).toEqual(['Uno.', 'Dos.', 'Tres.']);
    expect(dividirParrafos('')).toEqual([]);
  });

  it('separa las marcas [PENDIENTE] para destacarlas', () => {
    expect(segmentarPendientes('La línea mide [PENDIENTE: largo] km.')).toEqual([
      { texto: 'La línea mide ', pendiente: false },
      { texto: '[PENDIENTE: largo]', pendiente: true },
      { texto: ' km.', pendiente: false },
    ]);
    expect(segmentarPendientes('Sin marcas.')).toEqual([
      { texto: 'Sin marcas.', pendiente: false },
    ]);
  });

  it('resume estados, faltantes, tokens, latencia, modelos y respaldo', () => {
    const r = resumir([
      seccion('1.1', 'RESPALDADA', { modelo: 'b', tokensEntrada: 100, latenciaMs: 1000 }),
      seccion('1.2', 'PARCIAL', {
        modelo: 'a',
        tokensSalida: 50,
        latenciaMs: 3000,
        usoRespaldo: true,
      }),
      seccion('1.3', 'SIN_INFORMACION', { modelo: 'a', latenciaMs: 2000 }, 2),
    ]);
    expect(r.porEstado).toEqual({ RESPALDADA: 1, PARCIAL: 1, SIN_INFORMACION: 1 });
    expect(r.faltantes).toBe(2);
    expect(r.tokensEntrada).toBe(100);
    expect(r.tokensSalida).toBe(50);
    expect(r.latenciaPromedioMs).toBe(2000);
    expect(r.modelos).toEqual(['a', 'b']);
    expect(r.seccionesConRespaldo).toBe(1);
    expect(resumir([]).latenciaPromedioMs).toBe(0);
  });

  it('calcula el avance sin pasar de 100 ni dividir por cero', () => {
    expect(porcentajeAvance({ seccionesListas: 13, seccionesTotal: 26 })).toBe(50);
    expect(porcentajeAvance({ seccionesListas: 0, seccionesTotal: 0 })).toBe(0);
    expect(porcentajeAvance({ seccionesListas: 30, seccionesTotal: 26 })).toBe(100);
  });

  it('ordena los códigos de sección numéricamente', () => {
    expect(['1.10', '1.2', '1', '1.2.1'].sort(compararCodigo)).toEqual([
      '1',
      '1.2',
      '1.2.1',
      '1.10',
    ]);
  });

  it('acorta los SHA-256 de los fragmentos', () => {
    expect(idCorto('f526b42913823ebd37841895a66cf90c')).toBe('f526b429');
    expect(idCorto('corto')).toBe('corto');
  });
});

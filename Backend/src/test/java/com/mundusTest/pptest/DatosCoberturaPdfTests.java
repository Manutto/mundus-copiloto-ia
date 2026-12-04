package com.mundusTest.pptest;

import static org.junit.jupiter.api.Assertions.*;

import com.mundusTest.pptest.support.datos.DatosCoberturaPdf;
import java.util.*;
import org.junit.jupiter.api.Test;

class DatosCoberturaPdfTests {
  @Test
  void reanudaSinRepetirPaginasYSinHuecos() {
    var result =
        DatosCoberturaPdf.faltantes(
            140, List.of(new int[] {1, 25}, new int[] {20, 40}, new int[] {80, 90}), 50);
    assertEquals(2, result.size());
    assertArrayEquals(new int[] {41, 79}, result.get(0));
    assertArrayEquals(new int[] {91, 140}, result.get(1));
    assertTrue(DatosCoberturaPdf.faltantes(10, List.of(new int[] {1, 10}), 50).isEmpty());
  }

  @Test
  void conservaUltimoLoteCortoYRechazaRangosInvalidos() {
    var r = DatosCoberturaPdf.faltantes(101, List.of(), 50);
    assertEquals(3, r.size());
    assertArrayEquals(new int[] {101, 101}, r.get(2));
    assertThrows(
        IllegalStateException.class,
        () -> DatosCoberturaPdf.faltantes(10, List.of(new int[] {1, 11}), 50));
    assertArrayEquals(
        new int[] {601, 601},
        DatosCoberturaPdf.faltantes(601, List.of(new int[] {1, 600}), 10).get(0));
    assertThrows(
        IllegalArgumentException.class, () -> DatosCoberturaPdf.faltantes(5001, List.of(), 50));
  }
}

package com.mundusTest.pptest.support.datos;

import java.util.*;

/** Cobertura mecánica de páginas; no certifica que su contenido sea legible o correcto. */
public final class DatosCoberturaPdf {
  private DatosCoberturaPdf() {}

  public static List<int[]> faltantes(int total, List<int[]> ranges, int batch) {
    if (total < 1 || total > 5000 || batch < 1 || batch > 100)
      throw new IllegalArgumentException("PDF de 1–5000 páginas, lotes de 1–100");
    BitSet done = new BitSet(total + 1);
    for (int[] r : ranges) {
      if (r[0] < 1 || r[1] < r[0] || r[1] > total)
        throw new IllegalStateException("Rango guardado incompatible con el PDF");
      done.set(r[0], r[1] + 1);
    }
    List<int[]> result = new ArrayList<>();
    int page = 1;
    while (page <= total) {
      if (done.get(page)) {
        page++;
        continue;
      }
      int start = page;
      while (page <= total && !done.get(page) && page - start < batch) page++;
      result.add(new int[] {start, page - 1});
    }
    return result;
  }
}

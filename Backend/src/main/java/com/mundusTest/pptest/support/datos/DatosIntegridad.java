package com.mundusTest.pptest.support.datos;

import com.mundusTest.pptest.service.guias.SeaTextoPreparador;
import java.util.*;

/** Integridad mecánica, independiente de la validación humana del significado y diseño. */
public final class DatosIntegridad {
  private DatosIntegridad() {}

  @SuppressWarnings("unchecked")
  public static Map<String, String> verificar(Map<String, Object> result) {
    int from = ((Number) result.get("desde")).intValue(),
        to = ((Number) result.get("hasta")).intValue(),
        total = ((Number) result.get("total_paginas_pdf")).intValue();
    List<Map<String, Object>> pages = (List<Map<String, Object>>) result.get("paginas");
    if (from < 1
        || to < from
        || to > total
        || pages.size() != to - from + 1
        || !Objects.equals(result.get("cobertura_completa"), from == 1 && to == total))
      throw new IllegalStateException("Cobertura de páginas inconsistente");
    Map<String, String> blocks = new LinkedHashMap<>();
    Map<String, Integer> pageOf = new HashMap<>();
    Map<String, BitSet> coverage = new HashMap<>();
    for (int i = 0; i < pages.size(); i++) {
      var page = pages.get(i);
      int number = ((Number) page.get("pagina_pdf")).intValue();
      if (number != from + i) throw new IllegalStateException("Páginas fuera de orden");
      for (var block : (List<Map<String, Object>>) page.get("bloques")) {
        String id = (String) block.get("id"), text = (String) block.get("texto");
        if (id == null
            || blocks.putIfAbsent(id, text) != null
            || !SeaTextoPreparador.sha256(text).equals(block.get("sha256_texto")))
          throw new IllegalStateException("Bloque duplicado o hash incorrecto");
        pageOf.put(id, number);
        coverage.put(id, new BitSet(text.length()));
      }
    }
    for (var chunk : (List<Map<String, Object>>) result.get("fragmentos")) {
      String id = (String) chunk.get("bloque_id"), text = blocks.get(id);
      int start = ((Number) chunk.get("offset_inicio")).intValue(),
          end = ((Number) chunk.get("offset_fin")).intValue();
      if (text == null
          || !Objects.equals(pageOf.get(id), ((Number) chunk.get("pagina_pdf")).intValue()))
        throw new IllegalStateException("Fragmento sin bloque/página de origen");
      verificarCita(
          text, start, end, (String) chunk.get("texto"), (String) chunk.get("sha256_texto"));
      coverage.get(id).set(start, end);
    }
    for (var block : blocks.entrySet())
      for (int i = 0; i < block.getValue().length(); i++)
        if (!Character.isWhitespace(block.getValue().charAt(i))
            && !coverage.get(block.getKey()).get(i))
          throw new IllegalStateException("Texto de bloque sin fragmentar");
    return blocks;
  }

  public static void verificarCita(String source, int start, int end, String quote, String hash) {
    if (source == null
        || start < 0
        || end < start
        || end > source.length()
        || !source.substring(start, end).equals(quote)
        || !SeaTextoPreparador.sha256(quote).equals(hash))
      throw new IllegalStateException("Cita, offsets o hash no coinciden con el texto de origen");
  }
}

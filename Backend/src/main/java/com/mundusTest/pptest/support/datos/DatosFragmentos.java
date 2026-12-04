package com.mundusTest.pptest.support.datos;

import com.mundusTest.pptest.service.guias.SeaTextoPreparador;
import java.util.*;

/** HTML sin páginas: citas exactas sobre el texto completo versionado, en UTF-16. */
public final class DatosFragmentos {
  private DatosFragmentos() {}

  public static List<Map<String, Object>> html(Object version, String text) {
    List<Map<String, Object>> result = new ArrayList<>();
    int start = 0;
    while (start < text.length()) {
      while (start < text.length() && Character.isWhitespace(text.charAt(start))) start++;
      if (start == text.length()) break;
      int end = Math.min(start + 1600, text.length());
      if (end < text.length()
          && Character.isHighSurrogate(text.charAt(end - 1))
          && Character.isLowSurrogate(text.charAt(end))) end--;
      int trim = end;
      while (trim > start && Character.isWhitespace(text.charAt(trim - 1))) trim--;
      String quote = text.substring(start, trim), hash = SeaTextoPreparador.sha256(quote);
      result.add(
          Map.of(
              "id_fragmento",
              "html:" + version + ":" + start + ":" + trim,
              "version_id",
              version,
              "bloque_id",
              "html.texto",
              "offset_inicio",
              start,
              "offset_fin",
              trim,
              "texto",
              quote,
              "sha256_texto",
              hash,
              "algoritmo",
              "html-char1600-overlap180-v1",
              "validacion_humana",
              false));
      if (end == text.length()) break;
      int next = Math.max(start + 1, end - 180);
      if (Character.isLowSurrogate(text.charAt(next))
          && Character.isHighSurrogate(text.charAt(next - 1))) next--;
      start = next;
    }
    return result;
  }
}

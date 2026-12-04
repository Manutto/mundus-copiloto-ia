package com.mundusTest.pptest.support.datos;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Identifica menciones con evidencia literal. Nunca infiere otorgamiento ni ausencia de permisos.
 */
@Component
public class PermisoExtractor {
  private static final Pattern PAS =
      Pattern.compile(
          "(?iu)\\b(?:PAS\\s*(?:N[°ºo.]?\\s*)?|permiso(?:s)?\\s+(?:ambiental(?:es)?\\s+)?sectorial(?:es)?[^.;\\n"
              + "]{0,100}?(?:art[ií]culo|art\\.)\\s*(?:N[°ºo.]?\\s*)?)(\\d{2,3})(?!\\d)");
  private static final Pattern REGLAMENTO =
      Pattern.compile(
          "(?iu)(?:D\\.?\\s*S\\.?|decreto\\s+supremo)\\s*(?:N[°ºo.]?\\s*)?(40|95|30)\\s*(?:/|de\\s+)\\s*(2012|2001|1997|12|01|97)");

  public List<Mencion> extraer(String texto) {
    List<Mencion> result = new ArrayList<>();
    var matcher = PAS.matcher(texto);
    while (matcher.find()) {
      int start = Math.max(0, matcher.start() - 140),
          end = Math.min(texto.length(), matcher.end() + 240);
      String quote = texto.substring(start, end);
      String reglamento = "NO_IDENTIFICADO";
      var law = REGLAMENTO.matcher(quote);
      if (law.find()) reglamento = "DS " + law.group(1) + "/" + law.group(2);
      result.add(new Mencion(matcher.group(1), reglamento, quote, start, end));
    }
    return result;
  }

  public record Mencion(String articulo, String reglamento, String cita, int inicio, int fin) {}
}

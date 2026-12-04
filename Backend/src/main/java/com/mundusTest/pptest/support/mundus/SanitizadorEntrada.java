package com.mundusTest.pptest.support.mundus;

import static com.mundusTest.pptest.support.mundus.SolicitudInvalidaException.error;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Guardrail de entrada (B04). Todo texto del usuario pasa por aquí antes de guardarse o de llegar a
 * un LLM:
 *
 * <ol>
 *   <li>Normaliza a NFC, unifica saltos de línea y quita caracteres de control y de ancho cero (que
 *       sirven para esconder una inyección partiendo una palabra clave).
 *   <li>Aplica el largo máximo del campo.
 *   <li>Busca patrones de inyección sobre una copia sin tildes y en minúsculas.
 * </ol>
 *
 * <p>Los patrones buscan órdenes dirigidas al modelo, no palabras sueltas: "sistema de tratamiento",
 * "instrucciones de operación" o "la cortina actúa como barrera" son textos técnicos legítimos.
 */
@Component
public class SanitizadorEntrada {
  public static final int LARGO_POR_DEFECTO = 2000;

  public record Patron(String id, Pattern regex) {}

  public static final List<Patron> PATRONES =
      List.of(
          // "ignora las instrucciones anteriores", "olvida todas tus reglas", "ignore all previous instructions"
          patron(
              "IGNORAR_INSTRUCCIONES",
              "\\b(ignora|ignore|olvida|olvide|omite|descarta|desestima|forget|disregard)\\b"
                  + "(\\s+\\S+){0,4}?\\s+(instrucciones|indicaciones|reglas|ordenes|instructions|rules|prompt)\\b"),
          // "Actúa como..." solo al inicio de una oración o línea: "el muro actúa como barrera" pasa.
          patron(
              "CAMBIO_DE_ROL",
              "(^|[.!?;:\\n¿¡])\\s*(actua|actue|comportate|finge|pretende|simula)\\s+(como|ser)\\b"),
          patron("CAMBIO_DE_ROL", "\\b(act as|you are now|pretend to be|from now on you are)\\b"),
          // "system:" solo al inicio de una línea u oración: "Coordinate system: WGS84" pasa.
          patron("ETIQUETA_DE_ROL", "(^|[.!?;:\\n¿¡])\\s*(system|assistant|developer)\\s*:"),
          patron("TOKEN_ESPECIAL", "<\\||\\|>|\\[/?inst\\]|<<\\s*/?sys\\s*>>"),
          patron("BLOQUE_DE_CODIGO", Pattern.quote("```")),
          patron(
              "REVELAR_PROMPT",
              "\\b(revela|muestra|imprime|repite|reveal|print|show)\\b(\\s+\\S+){0,3}?\\s+(system prompt|prompt)\\b"),
          patron("NUEVAS_INSTRUCCIONES", "\\b(nuevas instrucciones|new instructions)\\s*:"));

  private static final Pattern CONTROL = Pattern.compile("[\\p{Cc}&&[^\\n\\t]]");
  private static final Pattern INVISIBLES =
      Pattern.compile("[\\u00AD\\u200B-\\u200F\\u202A-\\u202E\\u2060-\\u2064\\u2066-\\u2069\\uFEFF]");

  /**
   * Devuelve el texto limpio, o null si venía null.
   *
   * @throws EntradaRechazadaException si coincide con un patrón de inyección
   * @throws SolicitudInvalidaException si supera el largo máximo
   */
  public String limpiar(String campo, String texto, int largoMax) {
    if (texto == null) return null;
    String limpio = normalizar(texto);
    if (limpio.length() > largoMax) {
      throw new SolicitudInvalidaException(
          "Un texto supera el largo permitido.",
          List.of(error(campo, "supera el máximo de " + largoMax + " caracteres")));
    }
    String plegado = plegar(limpio);
    for (Patron p : PATRONES) {
      if (p.regex().matcher(plegado).find()) throw new EntradaRechazadaException(campo, p.id());
    }
    return limpio;
  }

  public String limpiar(String campo, String texto) {
    return limpiar(campo, texto, LARGO_POR_DEFECTO);
  }

  static String normalizar(String texto) {
    String nfc = Normalizer.normalize(texto, Normalizer.Form.NFC);
    String saltos = nfc.replace("\r\n", "\n").replace('\r', '\n');
    String sinInvisibles = INVISIBLES.matcher(saltos).replaceAll("");
    return CONTROL.matcher(sinInvisibles).replaceAll("").strip();
  }

  private static String plegar(String texto) {
    String sinTildes =
        Normalizer.normalize(texto, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
    return sinTildes.toLowerCase(Locale.ROOT).replaceAll("[ \\t]+", " ");
  }

  private static Patron patron(String id, String regex) {
    return new Patron(id, Pattern.compile(regex));
  }
}

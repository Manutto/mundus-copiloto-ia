package com.mundusTest.pptest.support.datos;

import com.mundusTest.pptest.service.datos.DatosHttp;
import java.net.URI;
import java.text.Normalizer;
import java.util.*;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.springframework.stereotype.Component;

/** Lee los índices públicos del SEA/SNIFA; no ejecuta JavaScript del portal. */
@Component
public class ExpedienteParser {
  public List<Enlace> enlaces(Document html) {
    Map<String, Enlace> result = new LinkedHashMap<>();
    for (Element a : html.select("a[href],iframe[src],embed[src],object[data]")) {
      String url =
          a.hasAttr("href")
              ? a.absUrl("href")
              : a.hasAttr("data") ? a.absUrl("data") : a.absUrl("src");
      try {
        url = DatosHttp.validar(url).toString();
        if (url.equals(html.baseUri())) continue;
        String lower = url.toLowerCase(Locale.ROOT);
        boolean data =
            lower.matches(".*\\.(pdf|docx|doc|xlsx|xls|zip)(?:[?#].*)?")
                || lower.contains("/documentos/documento.php?")
                || lower.contains("mostrardocumento?")
                || lower.contains("/general/descargar/")
                || lower.matches(
                    "https://firma\\.sea\\.gob\\.cl/publicaciones/\\d{4}/\\d{2}/\\d{2}/[0-9_]+(?:[?].*)?")
                || lower.matches(
                    "https://snifa\\.sma\\.gob\\.cl/(fiscalizacion|sancionatorio|instrumento)/ficha/\\d+(?:[?].*)?");
        if (!data) continue;
        String title = a.text().strip();
        if (title.isBlank()
            || title.equalsIgnoreCase("descargar")
            || title.equalsIgnoreCase("ver detalle")) {
          Element row = a.closest("tr");
          title = row == null ? URI.create(url).getPath() : row.text();
        }
        if (title.length() > 800) title = title.substring(0, 800);
        Element row = a.closest("tr");
        Map<String, Object> meta = new LinkedHashMap<>();
        if (row != null) meta.put("fila_indice", row.select("td").eachText());
        meta.put("indice_url", html.baseUri());
        String type = tipo(title, url);
        result.putIfAbsent(url, new Enlace(url, title, type, prioridad(type), meta));
      } catch (Exception ignored) {
        /* enlaces de navegación o dominios ajenos no se descargan */
      }
    }
    return new ArrayList<>(result.values());
  }

  public static String normalizar(String text) {
    return Normalizer.normalize(text, Normalizer.Form.NFD)
        .replaceAll("\\p{M}", "")
        .toLowerCase(Locale.ROOT);
  }

  public static String tipo(String title, String url) {
    String path = url.toLowerCase(Locale.ROOT);
    if (path.contains("snifa.sma.gob.cl/fiscalizacion/ficha/")) return "FISCALIZACION";
    if (path.contains("snifa.sma.gob.cl/sancionatorio/ficha/")) return "SANCIONATORIO";
    String t = normalizar(title + " " + url);
    if (t.contains("certificado") && t.contains("pas")) return "CERTIFICADO_PAS";
    if (t.matches(".*\\bpas[_ -]?\\d{2,3}.*")
        || t.contains("permiso ambiental")
        || t.contains("permisos ambientales")) return "PAS";
    if (t.contains("calificacion ambiental") || t.matches(".*\\brca\\b.*")) return "RCA";
    if (t.contains("consolidado de evaluacion") || t.matches(".*\\bice\\b.*")) return "ICE";
    if (t.contains("normativa")) return "NORMATIVA";
    if (t.contains("declaracion de impacto") || t.matches(".*\\bdia\\b.*")) return "DIA";
    if (t.contains("estudio de impacto") || t.matches(".*\\beia\\b.*")) return "EIA";
    if (t.contains("adenda")) return "ADENDA";
    if (t.contains("fiscalizacion")) return "FISCALIZACION";
    if (t.contains("sancionatorio")) return "SANCIONATORIO";
    if (t.contains("anexo")) return "ANEXO";
    return "ANTECEDENTE";
  }

  public static int prioridad(String type) {
    return switch (type) {
      case "CERTIFICADO_PAS", "PAS" -> 100;
      case "RCA" -> 90;
      case "ICE" -> 80;
      case "DIA", "EIA", "NORMATIVA" -> 70;
      case "ADENDA" -> 60;
      case "FISCALIZACION", "SANCIONATORIO" -> 50;
      case "ANEXO" -> 40;
      default -> 10;
    };
  }

  public Map<String, Object> estructuraHtml(Document original) {
    Document doc = original.clone();
    doc.select("script,style,nav,header,footer,noscript").remove();
    List<Map<String, Object>> blocks = new ArrayList<>();
    for (Element element : doc.select("h1,h2,h3,h4,p,li,table")) {
      if (element.parent() != null && element.parent().closest("table") != null) continue;
      String text = element.wholeText().strip();
      if (text.isBlank()) continue;
      Map<String, Object> block = new LinkedHashMap<>();
      block.put("id", "html-b" + (blocks.size() + 1));
      block.put("tipo", element.tagName().equals("table") ? "tabla_html" : "texto_html");
      block.put("texto", text);
      block.put(
          "sha256_texto", com.mundusTest.pptest.service.guias.SeaTextoPreparador.sha256(text));
      if (element.tagName().equals("table"))
        block.put(
            "filas", element.select("tr").stream().map(r -> r.select("th,td").eachText()).toList());
      blocks.add(block);
    }
    String full = doc.body() == null ? doc.text() : doc.body().wholeText().strip();
    return Map.of(
        "schema_version",
        "mundus-html-v1",
        "texto",
        full,
        "bloques",
        blocks,
        "validacion_humana",
        false,
        "contiene_llm",
        false);
  }

  public record Enlace(
      String url, String titulo, String tipo, int prioridad, Map<String, Object> metadatos) {}
}

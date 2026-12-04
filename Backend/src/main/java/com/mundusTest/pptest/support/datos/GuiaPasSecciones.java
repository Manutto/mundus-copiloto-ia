package com.mundusTest.pptest.support.datos;

import com.mundusTest.pptest.service.guias.SeaTextoPreparador;
import java.util.*;
import java.util.regex.Pattern;

/** Recorta capítulos literales. No transforma una recomendación de una guía en una obligación. */
public final class GuiaPasSecciones {
  private static final Pattern ARTICLE =
      Pattern.compile("(?iu)\\bPAS\\s+(?:del\\s+)?art[ií]culo\\s+(\\d{2,3})\\b");
  private static final Pattern CHAPTER =
      Pattern.compile("(?m)^\\h*(\\d{1,2})(?:\\.\\h+|\\h+)([^\\r\\n]{3,150})$");

  private GuiaPasSecciones() {}

  public static String articulo(String name) {
    var m = ARTICLE.matcher(name);
    return m.find() ? m.group(1) : null;
  }

  public static String categoria(String title) {
    String t = ExpedienteParser.normalizar(title);
    if (t.startsWith("contenidos tecnicos")) return "CONTENIDOS_TECNICOS_FORMALES";
    if (t.startsWith("requisitos")) return "REQUISITOS_OTORGAMIENTO";
    if (t.startsWith("aplicacion del permiso") || t.startsWith("aplicabilidad"))
      return "APLICABILIDAD";
    if (t.startsWith("otorgamiento") || t.startsWith("tramitacion"))
      return "TRAMITACION_OTORGAMIENTO";
    if (t.startsWith("permiso ambiental sectorial")) return "DESCRIPCION_PERMISO";
    if (t.startsWith("disposiciones generales")
        || t.startsWith("objeto de proteccion")
        || t.startsWith("anexo")
        || t.startsWith("bibliografia")
        || t.startsWith("referencias")) return "OTRO";
    return null;
  }

  public record Pagina(int numero, String texto, List<?> alertas) {}

  private record Marca(int pagina, int offset, String titulo, String categoria) {}

  public static List<Map<String, Object>> extraer(List<Pagina> pages) {
    List<Marca> marks = new ArrayList<>();
    for (int i = 0; i < pages.size(); i++) {
      Pagina p = pages.get(i);
      String text = p.texto();
      String prefix = ExpedienteParser.normalizar(text.substring(0, Math.min(250, text.length())));
      if (p.numero() < 4 || prefix.contains("tabla de contenidos") || prefix.contains("indice"))
        continue;
      var m = CHAPTER.matcher(text);
      while (m.find()) {
        String title = m.group(2).strip(), category = categoria(title);
        if (category != null && !title.matches(".*(?:\\.\\h*){3,}.*"))
          marks.add(new Marca(i, m.start(), m.group(1) + ". " + title, category));
      }
    }
    List<Map<String, Object>> sections = new ArrayList<>();
    for (int i = 0; i < marks.size(); i++) {
      Marca mark = marks.get(i);
      if (mark.categoria().equals("OTRO")) continue;
      Marca next = i + 1 < marks.size() ? marks.get(i + 1) : null;
      List<Map<String, Object>> fragments = new ArrayList<>();
      int last = next == null ? pages.size() - 1 : next.pagina();
      for (int j = mark.pagina(); j <= last; j++) {
        Pagina page = pages.get(j);
        int start = j == mark.pagina() ? mark.offset() : 0,
            end = next != null && j == next.pagina() ? next.offset() : page.texto().length();
        if (end <= start) continue;
        String quote = page.texto().substring(start, end);
        if (quote.isBlank()) continue;
        fragments.add(
            Map.of(
                "pagina_pdf",
                page.numero(),
                "offset_inicio",
                start,
                "offset_fin",
                end,
                "texto",
                quote,
                "sha256_texto",
                SeaTextoPreparador.sha256(quote),
                "alertas_pagina",
                page.alertas()));
      }
      if (!fragments.isEmpty())
        sections.add(
            Map.of(
                "id",
                "seccion-" + (sections.size() + 1),
                "titulo",
                mark.titulo(),
                "categoria",
                mark.categoria(),
                "fragmentos",
                fragments,
                "validacion_tecnica",
                false));
    }
    return sections;
  }
}

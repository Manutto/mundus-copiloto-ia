package com.mundusTest.pptest.support.datos;

import java.awt.Color;
import java.io.*;
import java.util.*;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.springframework.stereotype.Component;

/** Copia de lectura paginada de los apartados extraídos, sin resumir su texto. */
@Component
public class RcaPdf {
  @SuppressWarnings("unchecked")
  public byte[] generar(long id, Map<String, Object> data) throws IOException {
    try (var document = new PDDocument();
        var out = new ByteArrayOutputStream();
        var writer = new Paginas(document)) {
      document.getDocumentInformation().setTitle("RCA - " + data.get("nombre_proyecto"));
      document.getDocumentInformation().setAuthor("Mundus");
      writer.titulo("Información extraída de la RCA");
      writer.texto(String.valueOf(data.get("nombre_proyecto")), 12, true);
      var region = (Map<String, Object>) data.get("region");
      writer.texto("Región: " + region.get("nombre") + " (fuente: ficha oficial SEA).", 10, false);
      writer.texto("Expediente: " + data.get("expediente_id") + " | Extracción: " + id, 10, false);
      var coverage = (Map<String, Object>) data.get("cobertura");
      writer.texto(
          "RCA procesada: "
              + coverage.get("paginas_procesadas")
              + " de "
              + coverage.get("total_paginas_pdf")
              + " páginas; "
              + coverage.get("paginas_ocr")
              + " con OCR.",
          10,
          false);
      writer.espacio(8);
      writer.texto(
          "Copia de lectura de los datos extraídos. No sustituye la RCA oficial. Los apartados,"
              + " tablas y textos obtenidos por OCR requieren revisión. Las páginas citadas"
              + " corresponden al PDF original, no a este informe.",
          10,
          false);
      if (coverage.get("paginas_para_revisar_legibilidad") instanceof List<?> alerts
          && !alerts.isEmpty())
        writer.texto(
            "Atención: hay "
                + alerts.size()
                + " páginas con incidencias de legibilidad. Consulta el JSON y la RCA original"
                + " antes de usar su contenido.",
            10,
            true);

      for (String key : List.of("descripcion_proyecto", "impactos", "pas")) {
        writer.seccion(
            switch (key) {
              case "descripcion_proyecto" -> "Descripción del proyecto";
              case "impactos" -> "Impactos, medidas y seguimiento";
              default -> "Permisos Ambientales Sectoriales (PAS)";
            });
        if (key.equals("pas")) {
          writer.texto(String.valueOf(data.get("nota_pas")), 10, false);
          Set<Integer> articles = new TreeSet<>();
          for (var mention : (List<Map<String, Object>>) data.get("menciones_pas"))
            articles.add(Integer.parseInt(String.valueOf(mention.get("articulo"))));
          writer.texto(
              articles.isEmpty()
                  ? "No se identificaron menciones PAS automáticamente; esto no acredita su"
                        + " ausencia."
                  : "Artículos mencionados: "
                      + String.join(", ", articles.stream().map(String::valueOf).toList())
                      + ". Estado de otorgamiento: no determinado.",
              10,
              true);
        }
        var field = (Map<String, Object>) data.get(key);
        var sections = (List<Map<String, Object>>) field.get("secciones");
        if (sections.isEmpty())
          writer.texto(
              "No se pudo delimitar este apartado automáticamente. Revisa la RCA original o el"
                  + " texto completo disponible en el JSON.",
              10,
              false);
        for (var section : sections) {
          Integer lastPage = null;
          for (var fragment : (List<Map<String, Object>>) section.get("fragmentos")) {
            int page = ((Number) fragment.get("pagina_pdf")).intValue();
            if (!Objects.equals(lastPage, page)) {
              writer.referencia(
                  "Fuente: RCA, página " + page + ". Método: " + fragment.get("metodo") + ".");
              lastPage = page;
            }
            writer.texto(String.valueOf(fragment.get("texto")), 10, false);
          }
          writer.espacio(8);
        }
      }
      writer.seccion("Procedencia y alcance");
      writer.texto(
          "Este informe reúne los apartados extraídos de descripción del proyecto, impactos y PAS."
              + " El texto de las otras secciones de la RCA permanece disponible en el JSON. No se"
              + " incluyen anexos ni documentos referenciados. Los límites de los apartados, las"
              + " tablas y el OCR requieren revisión.",
          10,
          false);
      var original = (Map<String, Object>) data.get("original");
      writer.texto("Documento original: " + original.get("url"), 9, false);
      writer.texto("Índice oficial: " + original.get("indice_url"), 9, false);
      writer.texto("Versión del original: " + original.get("version_id"), 9, false);
      writer.texto("SHA-256 del original: " + original.get("sha256"), 9, false);
      writer.terminar();
      document.save(out);
      return out.toByteArray();
    }
  }

  private static class Paginas implements AutoCloseable {
    private static final float MARGIN = 46,
        WIDTH = PDRectangle.A4.getWidth() - MARGIN * 2,
        BOTTOM = 52;
    private final PDDocument document;
    private final PDType0Font regular, bold;
    private final Map<Integer, String> glyphs = new HashMap<>();
    private PDPageContentStream stream;
    private float y;

    Paginas(PDDocument document) throws IOException {
      this.document = document;
      regular = fuente(document, "DejaVuSans.ttf");
      bold = fuente(document, "DejaVuSans-Bold.ttf");
      nueva();
    }

    private static PDType0Font fuente(PDDocument document, String name) throws IOException {
      try (var input = RcaPdf.class.getResourceAsStream("/fonts/" + name)) {
        if (input == null) throw new IOException("Falta la fuente del informe PDF");
        return PDType0Font.load(document, input, true);
      }
    }

    private void nueva() throws IOException {
      close();
      var page = new PDPage(PDRectangle.A4);
      document.addPage(page);
      stream = new PDPageContentStream(document, page);
      draw(
          "RCA - Información extraída",
          regular,
          8.5f,
          MARGIN,
          PDRectangle.A4.getHeight() - 35,
          new Color(90, 90, 90));
      y = PDRectangle.A4.getHeight() - 67;
    }

    void espacio(float points) {
      y -= points;
    }

    void titulo(String value) throws IOException {
      texto(value, 17, true);
      espacio(9);
    }

    void seccion(String value) throws IOException {
      if (y < BOTTOM + 60) nueva();
      espacio(14);
      texto(value, 13, true);
      espacio(6);
    }

    void referencia(String value) throws IOException {
      if (y < BOTTOM + 52) nueva();
      espacio(7);
      texto(value, 8.5f, true);
    }

    void texto(String value, float size, boolean strong) throws IOException {
      var font = strong ? bold : regular;
      String safe = limpiar(value);
      float leading = size * 1.38f;
      for (String logical : safe.split("\\n", -1)) {
        String rest = logical.strip();
        if (rest.isEmpty()) {
          espacio(leading * .45f);
          continue;
        }
        while (!rest.isEmpty()) {
          int fit = 0;
          float width = 0;
          while (fit < rest.length()) {
            int cp = rest.codePointAt(fit);
            int next = fit + Character.charCount(cp);
            float advance = font.getStringWidth(rest.substring(fit, next)) * size / 1000;
            if (width + advance > WIDTH && fit > 0) break;
            width += advance;
            fit = next;
          }
          int end = fit;
          if (end < rest.length())
            for (int i = end - 1; i > 0; i--)
              if (Character.isWhitespace(rest.charAt(i))) {
                end = i;
                break;
              }
          String line = rest.substring(0, end).stripTrailing();
          if (y < BOTTOM + leading) nueva();
          draw(line, font, size, MARGIN, y, strong ? new Color(26, 64, 74) : new Color(32, 32, 32));
          y -= leading;
          rest = rest.substring(end).stripLeading();
        }
      }
      espacio(3);
    }

    private String limpiar(String text) throws IOException {
      var result = new StringBuilder();
      for (int cp : text.replace("\r\n", "\n").replace('\r', '\n').codePoints().toArray()) {
        if (cp == '\n') {
          result.append('\n');
          continue;
        }
        if (cp == '\t') {
          result.append("    ");
          continue;
        }
        if (cp >= 0x2010 && cp <= 0x2014) cp = '-';
        if (Character.isISOControl(cp)) {
          result.append(' ');
          continue;
        }
        String glyph = glyphs.get(cp);
        if (glyph == null) {
          glyph = new String(Character.toChars(cp));
          try {
            regular.encode(glyph);
            bold.encode(glyph);
          } catch (IllegalArgumentException e) {
            glyph = "[U+" + Integer.toHexString(cp).toUpperCase(Locale.ROOT) + "]";
          }
          glyphs.put(cp, glyph);
        }
        result.append(glyph);
      }
      return result.toString();
    }

    private void draw(
        String text, PDType0Font font, float size, float x, float baseline, Color color)
        throws IOException {
      stream.beginText();
      stream.setFont(font, size);
      stream.setNonStrokingColor(color);
      stream.newLineAtOffset(x, baseline);
      stream.showText(text);
      stream.endText();
    }

    void terminar() throws IOException {
      close();
      int total = document.getNumberOfPages();
      for (int i = 0; i < total; i++) {
        try (var footer =
            new PDPageContentStream(
                document, document.getPage(i), PDPageContentStream.AppendMode.APPEND, true, true)) {
          footer.beginText();
          footer.setFont(regular, 8);
          footer.setNonStrokingColor(new Color(95, 95, 95));
          footer.newLineAtOffset(MARGIN, 29);
          footer.showText(
              "Copia de lectura - revisión pendiente | Página " + (i + 1) + " de " + total);
          footer.endText();
        }
      }
    }

    @Override
    public void close() throws IOException {
      if (stream != null) {
        stream.close();
        stream = null;
      }
    }
  }
}

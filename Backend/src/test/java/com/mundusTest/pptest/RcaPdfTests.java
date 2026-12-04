package com.mundusTest.pptest;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.mundusTest.pptest.controller.datos.RcaController;
import com.mundusTest.pptest.service.datos.DatosTareas;
import com.mundusTest.pptest.service.datos.RcaService;
import com.mundusTest.pptest.support.datos.RcaPdf;
import java.util.*;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.text.*;
import org.junit.jupiter.api.Test;

class RcaPdfTests {
  private Map<String, Object> datos(String description) {
    var section =
        Map.of(
            "secciones",
            List.of(
                Map.of(
                    "fragmentos",
                    List.of(Map.of("pagina_pdf", 7, "metodo", "OCR", "texto", description)))));
    var data = new LinkedHashMap<String, Object>();
    data.put("nombre_proyecto", "Proyecto de prueba en Ñuble");
    data.put("expediente_id", "123");
    data.put("region", Map.of("nombre", "Ñuble"));
    data.put(
        "cobertura",
        Map.of(
            "paginas_procesadas",
            12,
            "total_paginas_pdf",
            12,
            "paginas_ocr",
            2,
            "paginas_para_revisar_legibilidad",
            List.of(Map.of("pagina_pdf", 7))));
    data.put("descripcion_proyecto", section);
    data.put("impactos", Map.of("secciones", List.of()));
    data.put(
        "pas",
        Map.of(
            "secciones",
            List.of(
                Map.of(
                    "fragmentos",
                    List.of(
                        Map.of(
                            "pagina_pdf",
                            8,
                            "metodo",
                            "NATIVO",
                            "texto",
                            "No corresponde solicitar PAS 140.\n"
                                + "Condición | valor\n"
                                + "Caudal | 2 m³/s"))))));
    data.put("menciones_pas", List.of(Map.of("articulo", "140")));
    data.put("nota_pas", "Las menciones no acreditan un permiso otorgado.");
    data.put("nota_extraccion", "El contenido requiere revisión. Los anexos no están incluidos.");
    data.put(
        "original",
        Map.of(
            "url",
            "https://firma.sea.gob.cl/" + "abcdef0123456789".repeat(70),
            "indice_url",
            "https://seia.sea.gob.cl/indice",
            "version_id",
            10,
            "sha256",
            "a".repeat(64)));
    return data;
  }

  @Test
  void conservaTextosLargosAcentosNegacionesYReferenciasSinSalirDeLosMargenes() throws Exception {
    StringBuilder body = new StringBuilder();
    for (int i = 0; i < 150; i++)
      body.append("Párrafo número ")
          .append(i)
          .append(": descripción íntegra, construcción, operación y cierre.\n");
    body.append("Último dato del proyecto.");
    byte[] bytes = new RcaPdf().generar(2, datos(body.toString()));
    try (var doc = PDDocument.load(bytes)) {
      assertTrue(doc.getNumberOfPages() > 3);
      String text = new PDFTextStripper().getText(doc);
      assertTrue(text.contains("Proyecto de prueba en Ñuble"));
      assertTrue(text.contains("Último dato del proyecto"));
      for (int i = 0; i < 150; i++)
        assertTrue(text.contains("Párrafo número " + i + ":"), "Párrafo perdido " + i);
      assertTrue(text.contains("No corresponde solicitar PAS 140."));
      assertTrue(text.contains("2 m³/s"));
      assertTrue(text.contains("Fuente: RCA, página 7. Método: OCR."));
      assertTrue(text.contains("No se pudo delimitar"));
      assertTrue(
          text.contains("Página " + doc.getNumberOfPages() + " de " + doc.getNumberOfPages()));
      new PDFTextStripper() {
        @Override
        protected void processTextPosition(TextPosition position) {
          assertTrue(position.getXDirAdj() >= 44);
          assertTrue(
              position.getXDirAdj() + position.getWidthDirAdj() <= PDRectangle.A4.getWidth() - 44,
              "Texto fuera del margen derecho");
          assertTrue(
              position.getYDirAdj() > 20 && position.getYDirAdj() < PDRectangle.A4.getHeight() - 20,
              "Texto fuera del margen vertical");
          super.processTextPosition(position);
        }
      }.getText(doc);
    }
  }

  @Test
  void descargaPdfVerificaLaExtraccionYConservaRepresentacionDeCaracteresSinGlifo()
      throws Exception {
    var service = mock(RcaService.class);
    when(service.obtener(8))
        .thenReturn(Map.of("datos", datos("Prueba 🌳 con\tcaracteres y control\u0000 final.")));
    var controller = new RcaController(service, mock(DatosTareas.class), new RcaPdf());
    var response = controller.exportarPdf(8);
    assertEquals("application/pdf", response.getHeaders().getContentType().toString());
    assertEquals(
        "attachment; filename=\"rca-8-simple.pdf\"",
        response.getHeaders().getFirst("Content-Disposition"));
    try (var doc = PDDocument.load(response.getBody())) {
      assertTrue(new PDFTextStripper().getText(doc).contains("[U+1F333]"));
    }
    verify(service).obtener(8);
    when(service.obtener(9)).thenThrow(new IllegalStateException("Cita alterada"));
    assertThrows(IllegalStateException.class, () -> controller.exportarPdf(9));
  }
}

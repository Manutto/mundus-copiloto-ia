package com.mundusTest.pptest;

import static org.junit.jupiter.api.Assertions.*;

import com.mundusTest.pptest.service.guias.PdfJsonService;
import com.mundusTest.pptest.service.guias.SeaPdfTextoExtractor;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.junit.jupiter.api.Test;

class PdfJsonServiceTests {
  private byte[] documento() throws IOException {
    try (var pdf = new PDDocument();
        var salida = new ByteArrayOutputStream()) {
      PDPage pagina = new PDPage();
      pdf.addPage(pagina);
      try (var contenido = new PDPageContentStream(pdf, pagina)) {
        contenido.beginText();
        contenido.setFont(PDType1Font.HELVETICA, 12);
        contenido.newLineAtOffset(80, 700);
        for (String linea :
            List.of("Art. 11 Ley 19.300", "1.5 m/s", "C = A / B", "100", "evalua-", "cion")) {
          contenido.showText(linea);
          contenido.newLineAtOffset(0, -18);
        }
        contenido.endText();
      }
      pdf.addPage(new PDPage());
      pdf.save(salida);
      return salida.toByteArray();
    }
  }

  @Test
  void conservaNumerosFormulasSaltosYTextoOriginalSinInventarTitulos() throws Exception {
    var json =
        new PdfJsonService(new SeaPdfTextoExtractor(600)).convertir(documento(), "prueba.pdf");
    var paginas = (List<?>) json.get("data");
    var primera = (Map<?, ?>) paginas.get(0);
    String texto = (String) primera.get("texto");
    for (String fragmento : List.of("19.300", "1.5 m/s", "C = A / B", "100", "evalua-")) {
      assertTrue(texto.contains(fragmento), fragmento);
    }
    assertFalse(texto.contains("###"));
    assertFalse(texto.contains("evaluacion"));
    assertTrue(((String) primera.get("texto_original")).contains("100"));
    assertTrue(((List<?>) ((Map<?, ?>) paginas.get(1)).get("alertas")).contains("SIN_TEXTO"));
    assertEquals(64, ((String) json.get("sha256_pdf")).length());
    assertEquals(false, json.get("estructura_visual_validada"));
    assertEquals(false, json.get("ocr_aplicado"));
  }

  @Test
  void usaElMismoLimiteDePaginasQueLaIngesta() throws Exception {
    byte[] bytes = documento();
    assertThrows(
        IOException.class,
        () -> new PdfJsonService(new SeaPdfTextoExtractor(1)).convertir(bytes, "prueba.pdf"));
  }
}

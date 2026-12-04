package com.mundusTest.pptest;

import static org.junit.jupiter.api.Assertions.*;

import com.mundusTest.pptest.service.guias.SeaPdfTextoExtractor;
import java.io.ByteArrayOutputStream;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.junit.jupiter.api.Test;

class SeaPdfTextoExtractorTests {
  @Test
  void extraeTextoConNumeroDePaginaSinMezclarPaginas() throws Exception {
    byte[] bytes;
    try (PDDocument pdf = new PDDocument();
        ByteArrayOutputStream salida = new ByteArrayOutputStream()) {
      for (String texto : new String[] {"Primera pagina SEA", "Segunda pagina SEIA"}) {
        PDPage pagina = new PDPage();
        pdf.addPage(pagina);
        try (PDPageContentStream contenido = new PDPageContentStream(pdf, pagina)) {
          contenido.beginText();
          contenido.setFont(PDType1Font.HELVETICA, 12);
          contenido.newLineAtOffset(80, 700);
          contenido.showText(texto);
          contenido.endText();
        }
      }
      pdf.save(salida);
      bytes = salida.toByteArray();
    }
    var resultado = new SeaPdfTextoExtractor(600).extraer(bytes);
    assertEquals(2, resultado.numeroPaginas());
    assertEquals(0, resultado.paginasSinTexto());
    assertEquals(1, resultado.paginas().get(0).get("pagina"));
    assertTrue(resultado.paginas().get(0).get("texto").toString().contains("Primera pagina SEA"));
    assertTrue(resultado.paginas().get(1).get("texto").toString().contains("Segunda pagina SEIA"));
    assertFalse(resultado.paginas().get(0).get("texto").toString().contains("Segunda pagina"));
  }
}

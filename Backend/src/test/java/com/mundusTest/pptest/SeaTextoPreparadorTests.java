package com.mundusTest.pptest;

import static org.junit.jupiter.api.Assertions.*;

import com.mundusTest.pptest.service.guias.SeaTextoPreparador;
import org.junit.jupiter.api.Test;

class SeaTextoPreparadorTests {
  @Test
  void normalizaSinEliminarNormativaNiSaltosDeParrafo() {
    String original = "Art. 11 de la Ley 19.300\r\n\r\nObligación\u00a0ambiental.\r\n";
    String limpio = SeaTextoPreparador.limpiar(original);
    assertTrue(limpio.contains("Ley 19.300"));
    assertTrue(limpio.contains("\n\n"));
    assertTrue(limpio.contains("Obligación ambiental"));
  }

  @Test
  void auditoriaNoConfundeBanderaConOCRReal() {
    assertTrue(SeaTextoPreparador.alertas("").contains("SIN_TEXTO"));
    assertTrue(SeaTextoPreparador.alertas("Portada").contains("TEXTO_ESCASO"));
    assertFalse(SeaTextoPreparador.alertas("A".repeat(100)).contains("SIN_TEXTO"));
  }

  @Test
  void fragmentosTienenOffsetsVerificablesYNoCruzanPagina() {
    String texto = "El artículo 11 contiene criterios ambientales. ".repeat(140);
    var fragmentos = SeaTextoPreparador.fragmentar(12, texto);
    assertTrue(fragmentos.size() > 2);
    for (var f : fragmentos) {
      assertEquals(12, f.pagina());
      assertEquals(f.texto(), texto.substring(f.inicio(), f.fin()));
      assertTrue(f.texto().length() <= SeaTextoPreparador.MAX_FRAGMENTO);
      assertEquals(64, f.sha256().length());
    }
  }

  @Test
  void limpiezaEsIdempotente() {
    String t = "Línea 1\r\n\r\n\r\n\r\nLínea 2\u00a0";
    assertEquals(
        SeaTextoPreparador.limpiar(t), SeaTextoPreparador.limpiar(SeaTextoPreparador.limpiar(t)));
  }
}

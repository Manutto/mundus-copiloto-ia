package com.mundusTest.pptest.service;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import org.junit.jupiter.api.Test;

class ExtractorDescargaTests {
  private final ExtractorDescarga descarga =
      new ExtractorDescarga("sea.gob.cl,www.sea.gob.cl", 1024);

  @Test
  void bloqueaDestinosInternosYDominiosDisfrazadosAntesDeConectar() {
    for (String url :
        new String[] {
          "http://www.sea.gob.cl/test.pdf",
          "https://localhost/test.pdf",
          "https://127.0.0.1/test.pdf",
          "https://169.254.169.254/",
          "https://www.sea.gob.cl.ejemplo.com/test.pdf",
          "https://www.sea.gob.cl@localhost/test.pdf",
          "https://www.sea.gob.cl:8443/test.pdf",
          "file:///etc/passwd",
          "URL inválida"
        }) {
      assertThrows(IOException.class, () -> descarga.descargar(url), url);
    }
  }

  @Test
  void conservaEscapesYConsultaYRetiraFragmento() throws IOException {
    assertEquals(
        "https://www.sea.gob.cl/a%20b.pdf?q=1",
        descarga.validar("https://www.sea.gob.cl/a%20b.pdf?q=1#page=2").toString());
  }
}

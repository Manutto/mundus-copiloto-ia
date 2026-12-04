package com.mundusTest.pptest;

import static org.junit.jupiter.api.Assertions.*;

import com.mundusTest.pptest.entity.SeaDocumento;
import com.mundusTest.pptest.service.guias.SeaCatalogoExcel;
import java.io.InputStream;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class SeaCatalogoExcelTests {

  @Test
  void leeIndiceOriginalYRecuperaEnlacesOcultos() throws Exception {
    byte[] archivo;
    try (InputStream stream = getClass().getResourceAsStream("/indice-sea-ejemplo.xlsx")) {
      assertNotNull(stream);
      archivo = stream.readAllBytes();
    }
    List<SeaDocumento> documentos = new SeaCatalogoExcel().leer(archivo);
    assertEquals(93, documentos.size());
    assertEquals(65, documentos.stream().filter(d -> d.tipoDocumento().equals("GUIA")).count());
    assertEquals(28, documentos.stream().filter(d -> d.tipoDocumento().equals("CRITERIO")).count());

    SeaDocumento primeraGuia = documentos.get(0);
    assertEquals(1, primeraGuia.idDocumento());
    // El Excel guarda los IDs como fórmulas ROW(), con resultados calculados.
    assertEquals(
        65,
        documentos.stream()
            .filter(d -> d.tipoDocumento().equals("GUIA"))
            .mapToInt(SeaDocumento::idDocumento)
            .max()
            .orElseThrow());
    assertEquals(
        28,
        documentos.stream()
            .filter(d -> d.tipoDocumento().equals("CRITERIO"))
            .mapToInt(SeaDocumento::idDocumento)
            .max()
            .orElseThrow());
    assertEquals("Vigente", primeraGuia.vigencia());
    Map<?, ?> links = (Map<?, ?>) primeraGuia.datos().get("enlaces");
    assertTrue(links.get("documento_pdf").toString().contains("sea.gob.cl"));
    assertEquals("GUIA", primeraGuia.datos().get("tipo_documento"));
  }
}

package com.mundusTest.pptest;

import static org.junit.jupiter.api.Assertions.*;

import com.mundusTest.pptest.dto.*;
import com.mundusTest.pptest.dto.DocumentoDescargadoDTO;
import com.mundusTest.pptest.dto.PilotoRequest;
import com.mundusTest.pptest.service.datos.DatosHttp;
import com.mundusTest.pptest.support.datos.DatosFragmentos;
import com.mundusTest.pptest.support.datos.DatosIntegridad;
import com.mundusTest.pptest.support.datos.ExpedienteParser;
import com.mundusTest.pptest.support.datos.PermisoExtractor;
import java.util.*;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.Test;

class DatosPreparacionTests {
  @Test
  void soloFuentesOficialesYRedireccionesSeguras() throws Exception {
    assertEquals(
        "https://seia.sea.gob.cl/archivos/a.pdf",
        DatosHttp.validar("http://seia.sea.gob.cl/archivos/a.pdf#page=2").toString());
    for (String url :
        List.of(
            "http://127.0.0.1/",
            "https://seia.sea.gob.cl.evil.example/x",
            "file:///etc/passwd",
            "https://user:pwd@seia.sea.gob.cl/a",
            "https://seia.sea.gob.cl:8080/a"))
      assertThrows(java.io.IOException.class, () -> DatosHttp.validar(url));
  }

  @Test
  void mencionesNegadasNoSeConviertenEnPermisosOtorgados() {
    var extractor = new PermisoExtractor();
    String text =
        "Según D.S. 40/2012, NO corresponde solicitar el PAS 140; el trámite fue desistido.";
    var mentions = extractor.extraer(text);
    assertEquals(1, mentions.size());
    var m = mentions.get(0);
    assertEquals("140", m.articulo());
    assertEquals("DS 40/2012", m.reglamento());
    assertEquals(text.substring(m.inicio(), m.fin()), m.cita());
    assertTrue(m.cita().contains("NO corresponde"));
    assertEquals(
        "NO_IDENTIFICADO", extractor.extraer("Se debe analizar el PAS 138.").get(0).reglamento());
    assertTrue(extractor.extraer("No existen permisos en este párrafo").isEmpty());
  }

  @Test
  void parserPreservaFilaYDescubreAnexosSinEjecutarScripts() {
    var doc =
        Jsoup.parse(
            """
<table id='tbldocumentos'><tr><td>1</td><td>001</td><td>folio</td><td><a href='/documentos/documento.php?idDocumento=2132014590'>Declaración de Impacto Ambiental</a></td><td>Titular</td><td>SEA</td><td>20/12/2016</td></tr></table>
<a href='http://seia.sea.gob.cl/archivos/PAS_140.pdf'>Anexo PAS 140</a>
<a href='https://evil.example/anexo.pdf'>Fuera</a><script>fetch('https://evil.example')</script>
<a href='https://snifa.sma.gob.cl/Instrumento/Index/1'>Normativa Ambiental</a>
""",
            "https://seia.sea.gob.cl/expediente/xhr_documentos.php?id_expediente=2132014586");
    var parser = new ExpedienteParser();
    var links = parser.enlaces(doc);
    assertEquals(2, links.size());
    assertEquals("DIA", links.get(0).tipo());
    assertEquals("PAS", links.get(1).tipo());
    assertEquals(7, ((List<?>) links.get(0).metadatos().get("fila_indice")).size());
    assertFalse(parser.estructuraHtml(doc).get("texto").toString().contains("fetch"));
    assertTrue(
        new DocumentoDescargadoDTO(
                "https://seia.sea.gob.cl/x",
                "application/octet-stream",
                "\n<html><body>Documento oficial</body></html>"
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8))
            .esHtml());
  }

  @Test
  void limitaPresupuestoYAreaDelPiloto() {
    var p =
        new PilotoRequest(
            -70.64, -33.45, -70.62, -33.42, "Providencia", List.of("2132014586"), 8, 25, true);
    p.validar();
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new PilotoRequest(-180, -90, 180, 90, "Providencia", List.of("1"), 8, 25, true)
                .validar());
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new PilotoRequest(
                    -70.64, -33.45, -70.62, -33.42, "Providencia", List.of("1"), 1000, 25, true)
                .validar());
  }

  @Test
  void fragmentosHtmlConservanUnicodeLimitesYCitas() {
    String text = "🌳 á 123 permiso; ".repeat(400);
    BitSet covered = new BitSet(text.length());
    for (var chunk : DatosFragmentos.html(1, text)) {
      int start = (int) chunk.get("offset_inicio"), end = (int) chunk.get("offset_fin");
      assertTrue(end - start <= 1600);
      assertFalse(Character.isLowSurrogate(text.charAt(start)));
      DatosIntegridad.verificarCita(
          text, start, end, (String) chunk.get("texto"), (String) chunk.get("sha256_texto"));
      covered.set(start, end);
    }
    for (int i = 0; i < text.length(); i++)
      if (!Character.isWhitespace(text.charAt(i))) assertTrue(covered.get(i));
  }
}

package com.mundusTest.pptest;

import static org.junit.jupiter.api.Assertions.*;

import com.mundusTest.pptest.dto.guias.PdfTextoExtraidoDTO;
import com.mundusTest.pptest.entity.*;
import com.mundusTest.pptest.repository.guias.*;
import com.mundusTest.pptest.service.guias.*;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(properties = "sea.guias.programacion-habilitada=false")
class PptestApplicationTests {
  @Autowired SeaSincronizacionService sincronizacion;
  @Autowired SeaRepositorio documentos;
  @Autowired SeaPdfRepositorio pdfs;
  @Autowired SeaPreparacionService preparacion;
  @Autowired SeaPreparacionConsultaService consulta;
  @Autowired JsonMapper mapper;
  @Autowired SeaExportacionJsonService exportacion;
  @Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;

  @Test
  void contextLoads() {}

  @Test
  @Transactional
  void importaPreparaYConsultaSinAlterarElOriginal() throws Exception {
    try (var input = getClass().getResourceAsStream("/indice-sea-ejemplo.xlsx")) {
      assertNotNull(input);
      var resultado = sincronizacion.importarArchivo(input.readAllBytes());
      assertEquals(93, resultado.get("total"));
    }
    assertTrue(documentos.obtener("GUIA", 1).containsKey("documento"));
    String texto = "Evaluacion ambiental del proyecto y sus impactos sobre el agua. ".repeat(50);
    var paginas = java.util.List.<Map<String, Object>>of(Map.of("pagina", 1, "texto", texto));
    var extraido = new PdfTextoExtraidoDTO(1, texto.length(), 0, paginas);
    byte[] original = "%PDF-fixture-integracion".getBytes(java.nio.charset.StandardCharsets.UTF_8);
    long version =
        pdfs.guardarVersion(
            "GUIA",
            1,
            "https://www.sea.gob.cl/prueba.pdf",
            "a".repeat(64),
            original,
            extraido,
            mapper.writeValueAsString(Map.of("paginas", paginas)));
    assertThrows(
        org.springframework.web.server.ResponseStatusException.class,
        () -> exportacion.exportar("GUIA", 1));
    assertEquals("LISTO", preparacion.prepararVersion(version, false).get("estado"));
    assertEquals("YA_PREPARADA", preparacion.prepararVersion(version, false).get("estado"));
    assertArrayEquals(original, pdfs.pdfActual("GUIA", 1));
    assertEquals(texto, pdfs.paginasActuales("GUIA", 1, 1, 1).get(0).get("texto"));
    assertEquals(1, consulta.paginas("GUIA", 1, 1, 1).size());
    assertFalse(consulta.fragmentos("GUIA", 1, 1, 5).isEmpty());
    assertFalse(consulta.buscar("agua", 10).isEmpty());
    assertEquals(93, consulta.documentos(500).size());
    assertEquals(1, ((Number) consulta.auditoria().get("pdf_preparados")).intValue());
    assertEquals("LISTO", consulta.detalle("GUIA", 1).get("preparacion_estado"));
    assertEquals(Boolean.TRUE, pdfs.listarVersiones("GUIA", 1).get(0).get("es_actual"));
    var exportado = exportacion.exportar("GUIA", 1);
    assertEquals("mundus-rag-json-v1", exportado.get("schema_version"));
    assertEquals(false, ((Map<?, ?>) exportado.get("calidad")).get("validado_para_llm"));
    var exportadas = (java.util.List<?>) exportado.get("paginas");
    assertEquals(texto, ((Map<?, ?>) exportadas.get(0)).get("texto_original"));
    var fragmentos = (java.util.List<?>) exportado.get("fragmentos");
    assertFalse(fragmentos.isEmpty());
    assertTrue(((Map<?, ?>) fragmentos.get(0)).containsKey("id_fragmento"));
    jdbc.update(
        "UPDATE sea_fragmento SET texto='CORRUPTO' WHERE version_id=? AND orden=1", version);
    assertThrows(
        org.springframework.web.server.ResponseStatusException.class,
        () -> exportacion.exportar("GUIA", 1));
  }
}

package com.mundusTest.pptest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mundusTest.pptest.controller.ddp.DdpController;
import com.mundusTest.pptest.service.ProyectoSeiaService;
import com.mundusTest.pptest.service.ProyectoSeiaService.CandidatoDdp;
import com.mundusTest.pptest.service.ddp.DdpFuenteSea;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.ArrayList;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@EnabledIfEnvironmentVariable(named = "PREPARADOR_PYTHON", matches = ".+")
class DdpCorpusIntegrationTests {
  @Autowired DdpController controller;
  @Autowired JdbcTemplate jdbc;
  @Autowired JsonMapper json;
  @MockitoBean ProyectoSeiaService proyectos;
  @MockitoBean DdpFuenteSea sea;

  @Test
  @Transactional
  void sincronizaSeccionaYExportaSinDuplicarElDocumento() throws Exception {
    var candidato = new CandidatoDdp("88882025", "Línea de prueba", "DIA", "Aprobado");
    when(proyectos.candidatosDdp(eq("b.1"), any(), anyInt())).thenReturn(List.of(candidato));
    when(sea.descargar(eq(candidato), any())).thenReturn(new DdpFuenteSea.Capitulo(
        "Descripción de Proyecto", "https://seia.sea.gob.cl/archivo/prueba.pdf",
        LocalDate.now().minusMonths(3), pdf()));
    var mvc = MockMvcBuilders.standaloneSetup(controller).build();
    for (int i = 0; i < 2; i++) {
      var respuesta = mvc.perform(post("/api/corpus/ddp/sincronizar").param("tipologia", "b"))
          .andExpect(status().isOk()).andExpect(jsonPath("$.documentos").value(1))
          .andExpect(jsonPath("$.fragmentos").value(2)).andReturn();
      String carpeta = json.readTree(respuesta.getResponse().getContentAsByteArray()).get("paquete").asString();
      Path salida = Path.of(carpeta);
      assertTrue(Files.isRegularFile(salida.resolve("manifest.json")));
      var filas = Files.readAllLines(salida.resolve("fragmentos.jsonl"));
      assertEquals(2, filas.size());
      var meta = json.readTree(filas.get(1)).get("metadatos");
      assertEquals("1.3.6", meta.get("seccion_ddp").asString());
      assertEquals("1.3.6", meta.get("secciones_ddp").get(0).asString());
      assertEquals("1.1", meta.get("seccion_ddp_origen").asString());
      assertEquals(2, meta.get("pagina_pdf").asInt());
    }
    mvc.perform(get("/api/corpus/ddp").param("tipologia", "b"))
        .andExpect(status().isOk());
    assertEquals(1, jdbc.queryForObject(
        "SELECT count(*) FROM ddp_documento WHERE expediente = ?", Integer.class, candidato.expediente()));
    assertEquals(2, jdbc.queryForObject("""
        SELECT count(*) FROM ddp_fragmento f JOIN ddp_documento d ON f.documento_id = d.id
        WHERE d.expediente = ?
        """, Integer.class, candidato.expediente()));
  }

  @Test
  @Transactional
  void conservaTodosLosCodigosC1DeUnaSeccionAgrupadaDelEia() throws Exception {
    var candidato = new CandidatoDdp("88882026", "Central de prueba", "EIA", "Aprobado");
    when(proyectos.candidatosDdp(eq("c."), any(), anyInt())).thenReturn(List.of(candidato));
    String titulo = "Cantidad y manejo de residuos, productos químicos y otras sustancias";
    when(sea.descargar(eq(candidato), any())).thenReturn(new DdpFuenteSea.Capitulo(
        "Descripción de Proyecto", "https://seia.sea.gob.cl/archivo/prueba-eia.pdf",
        LocalDate.now().minusMonths(3), pdf("1.7.8", titulo)));
    var mvc = MockMvcBuilders.standaloneSetup(controller).build();
    var respuesta = mvc.perform(post("/api/corpus/ddp/sincronizar").param("tipologia", "c."))
        .andExpect(status().isOk()).andExpect(jsonPath("$.documentos").value(1))
        .andExpect(jsonPath("$.fragmentos").value(2)).andReturn();
    String carpeta = json.readTree(respuesta.getResponse().getContentAsByteArray()).get("paquete").asString();
    var filas = Files.readAllLines(Path.of(carpeta).resolve("fragmentos.jsonl"));
    var meta = json.readTree(filas.get(1)).get("metadatos");
    assertEquals("1.7.8", meta.get("seccion_ddp_origen").asString());
    assertEquals("1.7.8", meta.get("seccion_ddp").asString());
    assertEquals(json.readTree("[\"1.7.8\",\"1.7.9\",\"1.7.10\"]"), meta.get("secciones_ddp"));
  }

  @Test
  @Transactional
  @EnabledIfEnvironmentVariable(named = "DDP_PRUEBA_PILOTO", matches = ".+")
  void sincronizaLosDiezPdfsDelPiloto() throws Exception {
    Path manifiesto = Path.of(System.getenv("DDP_PRUEBA_PILOTO"));
    var oficiales = json.readTree(manifiesto.toFile());
    var mvc = MockMvcBuilders.standaloneSetup(controller).build();
    for (String tipologia : List.of("b.1", "c.")) {
      var candidatas = new ArrayList<CandidatoDdp>();
      for (var ficha : oficiales) {
        if (!tipologia.equals(ficha.get("tipologia_seia").asString())) continue;
        String id = ficha.get("expediente").asString();
        var candidato = new CandidatoDdp(id, ficha.get("nombre").asString(),
            "DIA", ficha.get("estado").asString());
        candidatas.add(candidato);
        when(sea.descargar(eq(candidato), any())).thenReturn(new DdpFuenteSea.Capitulo(
            ficha.get("titulo_capitulo").asString(), ficha.get("pdf").asString(),
            LocalDate.parse(ficha.get("fecha_ingreso").asString()),
            Files.readAllBytes(manifiesto.resolveSibling("ddp-" + id + ".pdf"))));
      }
      when(proyectos.candidatosDdp(eq(tipologia), any(), anyInt())).thenReturn(candidatas);
      var sincronizacion = mvc.perform(post("/api/corpus/ddp/sincronizar")
            .param("tipologia", tipologia)).andExpect(status().isOk()).andReturn();
      var datos = json.readTree(sincronizacion.getResponse().getContentAsByteArray());
      System.out.println("Piloto DdP " + tipologia + " " + datos);
      assertEquals(5, datos.get("documentos").asInt(), datos.toString());
      mvc.perform(get("/api/corpus/ddp").param("tipologia", tipologia))
          .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(5));
    }
  }

  private byte[] pdf() throws Exception {
    return pdf("1.1", "Vida útil del proyecto");
  }

  private byte[] pdf(String codigo, String titulo) throws Exception {
    try (var pdf = new PDDocument(); var salida = new ByteArrayOutputStream()) {
      agregarPagina(pdf, "ÍNDICE DE CONTENIDOS", "1 DESCRIPCIÓN DE PROYECTO .......... 2",
          codigo + " " + titulo + " .......... 2", "ÍNDICE DE TABLAS");
      agregarPagina(pdf, "1 DESCRIPCIÓN DE PROYECTO", "Texto de introducción del proyecto.",
          codigo + " " + titulo, "Ejemplo de una sección con evidencia para la prueba.");
      pdf.save(salida);
      return salida.toByteArray();
    }
  }

  private void agregarPagina(PDDocument pdf, String... lineas) throws Exception {
    var pagina = new PDPage();
    pdf.addPage(pagina);
    try (var stream = new PDPageContentStream(pdf, pagina)) {
      stream.beginText();
      stream.setFont(PDType1Font.HELVETICA, 12);
      stream.newLineAtOffset(50, 700);
      for (String linea : lineas) {
        stream.showText(linea);
        stream.newLineAtOffset(0, -20);
      }
      stream.endText();
    }
  }
}

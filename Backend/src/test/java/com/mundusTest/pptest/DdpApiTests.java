package com.mundusTest.pptest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mundusTest.pptest.controller.ddp.DdpController;
import com.mundusTest.pptest.dto.DocumentoDescargadoDTO;
import com.mundusTest.pptest.repository.ddp.DdpRepositorio;
import com.mundusTest.pptest.service.ProyectoSeiaService.CandidatoDdp;
import com.mundusTest.pptest.service.datos.DatosHttp;
import com.mundusTest.pptest.service.ddp.DdpFuenteSea;
import com.mundusTest.pptest.service.ddp.DdpService;
import com.mundusTest.pptest.support.datos.ExpedienteParser;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class DdpApiTests {
  @Test
  void descargaCapituloTresDesdeLaPresentacionInicial() throws Exception {
    var http = mock(DatosHttp.class);
    String expediente = "https://seia.sea.gob.cl/expediente/xhr_expediente2.php?id_expediente=1234";
    String dia = "https://seia.sea.gob.cl/documentos/documento.php?idDocumento=24";
    String pdf = "https://seia.sea.gob.cl/archivos/capitulo-3.pdf";
    when(http.descargar(expediente)).thenReturn(html(expediente,
        "<a href='" + dia + "'>Declaración de impacto ambiental (DIA)</a>"));
    when(http.descargar(dia)).thenReturn(html(dia,
        "Fecha de ingreso al sistema electrónico: 18 de noviembre de 2025 "
        + "<a href='" + pdf + "'>Capítulo 3. Descripción de proyecto</a>"));
    when(http.descargar(pdf)).thenReturn(new DocumentoDescargadoDTO(pdf, "application/pdf",
        "%PDF-1.7".getBytes(StandardCharsets.US_ASCII)));

    var capitulo = new DdpFuenteSea(http, new ExpedienteParser()).descargar(
        new CandidatoDdp("1234", "Proyecto de prueba", "DIA", "Aprobado"), LocalDate.of(2024, 12, 1));
    assertEquals(pdf, capitulo.url());
    assertEquals(LocalDate.of(2025, 11, 18), capitulo.fecha());
  }

  private DocumentoDescargadoDTO html(String url, String contenido) {
    return new DocumentoDescargadoDTO(url, "text/html",
        contenido.getBytes(StandardCharsets.ISO_8859_1));
  }

  @Test
  void listaTipologiaNormalizadaYRechazaEntradaInvalida() throws Exception {
    var repo = mock(DdpRepositorio.class);
    when(repo.listar("b.1")).thenReturn(List.of(Map.of("tipologia", "b.1")));
    var mvc = MockMvcBuilders.standaloneSetup(
        new DdpController(new DdpService(null, null, null, repo, null, null))).build();
    mvc.perform(get("/api/corpus/ddp").param("tipologia", "b"))
        .andExpect(status().isOk()).andExpect(jsonPath("$[0].tipologia").value("b.1"));
    mvc.perform(post("/api/corpus/ddp/sincronizar").param("tipologia", "b").param("anios", "3"))
        .andExpect(status().isBadRequest());
  }
}

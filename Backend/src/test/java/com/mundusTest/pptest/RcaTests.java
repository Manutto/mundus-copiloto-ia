package com.mundusTest.pptest;

import static org.junit.jupiter.api.Assertions.*;

import com.mundusTest.pptest.dto.*;
import com.mundusTest.pptest.dto.DocumentoDescargadoDTO;
import com.mundusTest.pptest.dto.RcaSeleccionRequest;
import com.mundusTest.pptest.repository.datos.DatosRepositorio;
import com.mundusTest.pptest.service.datos.DatosHttp;
import com.mundusTest.pptest.service.datos.DatosPreparacionService;
import com.mundusTest.pptest.service.datos.DatosTareas;
import com.mundusTest.pptest.service.datos.RcaService;
import com.mundusTest.pptest.support.datos.DatosIntegridad;
import com.mundusTest.pptest.support.datos.ExpedienteParser;
import com.mundusTest.pptest.support.datos.RcaExtractor;
import java.util.*;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.Test;

class RcaTests {
  @Test
  void conservaDeclaracionExplicitaDeNoRequerirPasSinInventarArticulos() {
    var data =
        new RcaExtractor()
            .extraer(
                List.of(
                    page(
                        1,
                        "11. Que el proyecto no requiere ninguno de los permisos ambientales"
                            + " sectoriales señalados en el Título VII del D.S N° 30/97.\n"
                            + "12. Que se hace cargo de los impactos ambientales.",
                        "OCR",
                        List.of("OCR_REQUIERE_REVISION"))),
                1);
    RcaExtractor.verificar(data);
    assertEquals("EXTRAIDO_POR_CONSIDERANDOS_REVISAR", ((Map<?, ?>) data.get("pas")).get("estado"));
    assertTrue(data.get("pas").toString().contains("no requiere ninguno"));
    assertTrue(((List<?>) data.get("menciones_pas")).isEmpty());
  }

  @Test
  void reconoceNumeracionConGuionYLocalizacionDelProyectoSinIncluirElResuelvo() {
    var pages =
        List.of(
            page(
                1,
                "CONSIDERANDO:\n"
                    + "3.- Que el Proyecto Modificación del Plan Regulador se materializará en la"
                    + " comuna de Peñalolén.\n"
                    + "3.1 Características del proyecto\n"
                    + "Condiciones de poblamiento.\n"
                    + "8.- Que los impactos ambientales se describen aquí.\n"
                    + "10.- Que se identifican contenidos técnicos del permiso ambiental sectorial"
                    + " del artículo 95 del D.S. 30/97.\n"
                    + "RESUELVE:\n"
                    + "1. Calificar favorablemente. El Proyecto consiste en lo descrito en sus"
                    + " antecedentes.",
                "OCR",
                List.of("OCR_REQUIERE_REVISION")));
    var data = new RcaExtractor().extraer(pages, 1);
    RcaExtractor.verificar(data);
    assertTrue(((List<?>) data.get("campos_sin_delimitar")).isEmpty());
    assertTrue(data.get("descripcion_proyecto").toString().contains("Condiciones de poblamiento"));
    assertFalse(data.get("descripcion_proyecto").toString().contains("Calificar favorablemente"));
    assertTrue(data.get("pas").toString().contains("artículo 95"));
  }

  @Test
  void noRecortaUnApartadoEnUnQueMinusculoDentroDeUnaLineaEnvuelta() {
    var pages =
        List.of(
            page(
                1,
                "CONSIDERANDO:\n\n"
                    + "Que el Proyecto consiste en recuperar un terreno.\n"
                    + "Se cerrarán los caminos de modo\n"
                    + "que impida el ingreso de vehículos.\n"
                    + "3.6 Cronograma de actividades\n"
                    + "Cierre en diciembre de 1999.\n\n"
                    + "Que los impactos ambientales se analizan a continuación.\n"
                    + "Se tomarán medidas para asegurar\n"
                    + "que el efecto se mantenga controlado.\n\n"
                    + "Que se describen los contenidos técnicos del permiso ambiental sectorial del"
                    + " Art. 87 del D.S. 30/97.",
                "OCR",
                List.of("OCR_REQUIERE_REVISION")));
    var data = new RcaExtractor().extraer(pages, 1);
    RcaExtractor.verificar(data);
    assertTrue(data.get("descripcion_proyecto").toString().contains("Cierre en diciembre de 1999"));
    assertFalse(
        data.get("descripcion_proyecto").toString().contains("impactos ambientales se analizan"));
    assertTrue(data.get("impactos").toString().contains("que el efecto se mantenga controlado"));
  }

  @Test
  void reconoceResolucionEscaneadaHistoricaPorSuParteResolutivaSinAceptarUnOficioGenerico() {
    assertTrue(
        RcaService.reconoceContenidoRca(
            List.of(
                Map.of("texto_lectura", "RESOLUCIÓN EXENTA N° 204/99\nVISTOS"),
                Map.of("texto_lectura", "CONSIDERANDO"),
                Map.of(
                    "texto_lectura",
                    "RESUELVE:\nCalificar ambientalmente favorable el Proyecto."))));
    assertTrue(
        RcaService.reconoceContenidoRca(
            List.of(Map.of("texto_lectura", "CALIFICA\nAMBIENTALMENTE PROYECTO QUE INDICA"))));
    assertFalse(
        RcaService.reconoceContenidoRca(
            List.of(
                Map.of(
                    "texto_lectura",
                    "Oficio de observaciones. Calificar ambientalmente favorable es un ejemplo"
                        + " citado."))));
    assertFalse(
        RcaService.reconoceContenidoRca(
            List.of(
                Map.of(
                    "texto_lectura",
                    "RESOLUCIÓN EXENTA sobre otra materia. RESUELVE otro trámite."))));
  }

  @Test
  @SuppressWarnings("unchecked")
  void reconoceRcaHistoricaOcrSinOrdinalYSeparaReferenciasGeneralesDePasEspecificos() {
    var pages =
        List.of(
            page(
                1,
                "CALIFICA AMBIENTALMENTE PROYECTO QUE INDICA\n"
                    + "CONSIDERANDO:\n"
                    + "1 Que la Comisión debe velar por los requisitos aplicables al proyecto.\n"
                    + "2 Que el derecho a emprender actividades está sujeto a requisitos y"
                    + " condiciones de los permisos ambientales sectoriales cuando corresponda.\n"
                    + "3 Que el Proyecto consiste en recuperar suelos y construir una plaza.\n"
                    + "3.1 Localización\n"
                    + "Región Metropolitana.\n"
                    + "3.2 Construcción\n"
                    + "Descripción íntegra de obras.",
                "OCR",
                List.of("OCR_REQUIERE_REVISION")),
            page(
                2,
                "Continuación de la descripción y cierre.\n"
                    + "6 Que los impactos ambientales se describen a continuación:\n"
                    + "No presenta riesgo para la salud de la población.\n"
                    + "14, Que se han señalado los contenidos técnicos y formales del permiso"
                    + " ambiental sectorial del Art. 87 del D.S. 30/97.\n"
                    + "Condiciones del permiso.\n"
                    + "16 Que los efectos del artículo 11 de la Ley N° 19.300 se analizaron"
                    + " conservando sus negaciones.\n"
                    + "RESUELVE:\n"
                    + "1. Calificar favorablemente el proyecto.",
                "OCR",
                List.of("OCR_REQUIERE_REVISION")));
    var data = new RcaExtractor().extraer(pages, 2);
    RcaExtractor.verificar(data);
    for (String field : List.of("descripcion_proyecto", "impactos", "pas"))
      assertEquals(
          "EXTRAIDO_POR_CONSIDERANDOS_REVISAR", ((Map<?, ?>) data.get(field)).get("estado"), field);
    var pas = ((Map<?, ?>) data.get("pas")).get("secciones");
    assertTrue(pas.toString().contains("Condiciones del permiso"));
    assertFalse(pas.toString().contains("derecho a emprender"));
    var description = ((Map<?, ?>) data.get("descripcion_proyecto")).get("secciones");
    assertTrue(description.toString().contains("Continuación de la descripción y cierre"));
    assertFalse(description.toString().contains("No presenta riesgo"));
    assertFalse(data.get("impactos").toString().contains("Calificar favorablemente"));
    var mentions = (List<Map<String, Object>>) data.get("menciones_pas");
    assertTrue(
        mentions.stream()
            .anyMatch(
                m -> m.get("articulo").equals("87") && m.get("reglamento").equals("DS 30/97")));
    assertTrue(((List<?>) data.get("campos_sin_delimitar")).isEmpty());
  }

  @Test
  void unFalloNoDetieneLosDemasExpedientesSeleccionados() throws Exception {
    var repo = org.mockito.Mockito.mock(DatosRepositorio.class);
    var http = org.mockito.Mockito.mock(DatosHttp.class);
    var seia = org.mockito.Mockito.mock(com.mundusTest.pptest.service.ProyectoSeiaService.class);
    var tasks = org.mockito.Mockito.mock(DatosTareas.class);
    var prep = org.mockito.Mockito.mock(DatosPreparacionService.class);
    org.mockito.Mockito.when(repo.json(org.mockito.ArgumentMatchers.any())).thenReturn("{}");
    org.mockito.Mockito.when(seia.obtenerEia("1"))
        .thenThrow(new IllegalArgumentException("Fuente no disponible"));
    org.mockito.Mockito.when(seia.obtenerEia("2"))
        .thenReturn(Map.of("tipo", "EIA", "attributes", Map.of("NOMBRE_PROYECTO", "EIA sin RCA")));
    org.mockito.Mockito.when(http.descargar(org.mockito.ArgumentMatchers.anyString()))
        .thenReturn(
            new DocumentoDescargadoDTO(
                "https://seia.sea.gob.cl/indice",
                "text/html",
                "<html><body>Sin resolución todavía</body></html>"
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    var data =
        new RcaService(repo, http, new ExpedienteParser(), prep, tasks, seia, new RcaExtractor())
            .lote(List.of("1", "2"), 10);
    var results = (List<?>) data.get("proyectos");
    assertEquals(2, data.get("procesados"));
    assertEquals("ERROR", ((Map<?, ?>) results.get(0)).get("estado"));
    assertEquals("SIN_RCA_LOCALIZADA", ((Map<?, ?>) results.get(1)).get("estado"));
    org.mockito.Mockito.verify(seia).obtenerEia("2");
    org.mockito.Mockito.verifyNoInteractions(prep);
  }

  private Map<String, Object> page(int n, String text, String method, List<String> alerts) {
    return Map.of(
        "pagina_pdf",
        n,
        "metodo",
        method,
        "texto_nativo_original",
        text,
        "sha256_texto_nativo",
        DatosRepositorio.hash(text.getBytes(java.nio.charset.StandardCharsets.UTF_8)),
        "texto_lectura",
        text,
        "alertas",
        alerts,
        "bloques",
        List.of(
            Map.of(
                "id",
                "p" + n + "-b1",
                "texto",
                text,
                "tipo",
                method.equals("OCR") ? "ocr" : "texto")));
  }

  @Test
  @SuppressWarnings("unchecked")
  void conservaDescripcionEnteraEntrePaginasYCitasUnicodeSinConfundirPermisos() {
    var pages =
        List.of(
            page(
                1,
                "VISTOS\n"
                    + "1°. El Estudio de Impacto Ambiental\n"
                    + "CONSIDERANDO\n"
                    + "4°. Que la descripción del Proyecto es la siguiente:\n"
                    + "4.1 Obras 🌳\n"
                    + "Inicio de descripción.",
                "NATIVO",
                List.of()),
            page(
                2,
                "Continuación íntegra, construcción, operación y cierre.\n"
                    + "5°. Que los efectos del artículo 11 se describen:\n"
                    + "Impacto ambiental sobre el suelo.\n"
                    + "6°. Que se justifican los demás efectos del artículo 11:\n"
                    + "No genera riesgo indicado.\n"
                    + "7°. Que las medidas de mitigación son:\n"
                    + "Restauración.",
                "NATIVO",
                List.of()),
            page(
                3,
                "9°. Que resultan aplicables los siguientes permisos ambientales sectoriales:\n"
                    + "9.1 No requiere de permisos únicamente ambientales.\n"
                    + "9.2 Permiso del Artículo 71 del Código Sanitario, según se establece en el"
                    + " Artículo 140 del RSEIA, D.S. 40/2012.\n"
                    + "Artículo 609 del Código Civil y artículo 171 del Código de Aguas. Artículo"
                    + " 18 del RSEIA.\n"
                    + "NO corresponde solicitar PAS 138.\n"
                    + "10. Que el cumplimiento de normativa es el siguiente:\n"
                    + "Otra materia.",
                "OCR",
                List.of("OCR_REQUIERE_REVISION")));
    var data = new RcaExtractor().extraer(pages, 3);
    var sections =
        (List<Map<String, Object>>) ((Map<?, ?>) data.get("descripcion_proyecto")).get("secciones");
    assertEquals(1, sections.size());
    var refs = (List<Map<String, Object>>) sections.get(0).get("fragmentos");
    assertEquals(2, refs.size());
    assertTrue(refs.toString().contains("operación y cierre"));
    assertFalse(refs.toString().contains("Impacto ambiental"));
    for (var section : List.of("descripcion_proyecto", "impactos", "pas"))
      for (var s : (List<Map<String, Object>>) ((Map<?, ?>) data.get(section)).get("secciones"))
        for (var ref : (List<Map<String, Object>>) s.get("fragmentos")) {
          String original =
              (String)
                  ((List<Map<String, Object>>)
                          pages.get(((Number) ref.get("pagina_pdf")).intValue() - 1).get("bloques"))
                      .get(0)
                      .get("texto");
          DatosIntegridad.verificarCita(
              original,
              (int) ref.get("offset_inicio"),
              (int) ref.get("offset_fin"),
              (String) ref.get("texto"),
              (String) ref.get("sha256_texto"));
        }
    var mentions = (List<Map<String, Object>>) data.get("menciones_pas");
    assertTrue(mentions.stream().anyMatch(m -> m.get("articulo").equals("140")));
    assertFalse(
        mentions.stream()
            .anyMatch(m -> List.of("71", "609", "171", "18").contains(m.get("articulo"))));
    assertTrue(
        mentions.stream().anyMatch(m -> m.get("texto").toString().contains("NO corresponde")));
    assertTrue(
        mentions.stream().allMatch(m -> m.get("estado_otorgamiento").equals("NO_DETERMINADO")));
    assertEquals(1, ((Map<?, ?>) data.get("cobertura")).get("paginas_ocr"));
    assertEquals(false, data.get("contiene_llm"));
    RcaExtractor.verificar(data);
    var altered = new LinkedHashMap<>(refs.get(0));
    altered.put("texto", "Cita alterada");
    var alteredSections = new LinkedHashMap<>(sections.get(0));
    alteredSections.put("fragmentos", List.of(altered));
    data.put("descripcion_proyecto", Map.of("secciones", List.of(alteredSections)));
    assertThrows(IllegalStateException.class, () -> RcaExtractor.verificar(data));
  }

  @Test
  void faltaEncabezadoConservaTextoYExponeOCRFallidoYNoAceptaCoberturaParcial() {
    var p =
        page(
            1,
            "Texto sin estructura conocida.",
            "NATIVO",
            List.of("OCR_NO_COMPLETADO:TimeoutExpired"));
    var data = new RcaExtractor().extraer(List.of(p), 1);
    assertEquals(
        "NO_DELIMITADO_REVISAR_RCA_COMPLETA",
        ((Map<?, ?>) data.get("descripcion_proyecto")).get("estado"));
    assertTrue(data.get("paginas").toString().contains("sin estructura"));
    assertFalse(
        ((List<?>) ((Map<?, ?>) data.get("cobertura")).get("paginas_para_revisar_legibilidad"))
            .isEmpty());
    assertThrows(IllegalArgumentException.class, () -> new RcaExtractor().extraer(List.of(p), 2));
    assertThrows(
        IllegalArgumentException.class, () -> new RcaExtractor().extraer(List.of(p, p), 1));
  }

  @Test
  void encuentraFirmadosSinExtensionYExcluyeNotificacionesDeRca() {
    var links =
        new ExpedienteParser()
            .enlaces(
                Jsoup.parse(
                    """
<table><tr><td>50</td><td><a href='https://firma.sea.gob.cl/publicaciones/2026/08/31/123_456'>Resolución de Calificación Ambiental (RCA)</a></td></tr></table>
<a href='/archivos/notifica.pdf'>Notificación ciudadana: Resolución de Calificación Ambiental (RCA)</a>
<a href='https://evil.example/rca.pdf'>Resolución de Calificación Ambiental</a>
""",
                    "https://seia.sea.gob.cl/expediente/xhr_documentos.php?id_expediente=1"));
    assertEquals(2, links.size());
    assertTrue(RcaService.esRca(links.get(0)));
    assertFalse(RcaService.esRca(links.get(1)));
    assertEquals(2, ((List<?>) links.get(0).metadatos().get("fila_indice")).size());
  }

  @Test
  void seleccionValidaTodosLosIdsSinDependenciaDelMapa() {
    assertEquals(List.of("1", "2"), new RcaSeleccionRequest(List.of("1", "2", "1")).validar());
    assertThrows(
        IllegalArgumentException.class,
        () -> new RcaSeleccionRequest(List.of("1 OR 1=1")).validar());
    assertThrows(
        IllegalArgumentException.class,
        () -> new RcaSeleccionRequest(Collections.nCopies(101, "1")).validar());
  }
}

package com.mundusTest.pptest;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.mundusTest.pptest.config.SeiaApiConfig;
import com.mundusTest.pptest.controller.ProyectoSeiaController;
import com.mundusTest.pptest.service.ProyectoSeiaFiltros;
import com.mundusTest.pptest.service.ProyectoSeiaService;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

public class ProyectoSeiaServiceTests {

  @Test
  void validaSeleccionEnCapaEiaSinConfiarEnCoordenadasNiEnlacesDelCliente() {
    mockServer
        .expect(
            r -> {
              assertTrue(r.getURI().getPath().endsWith("/1/query"));
              assertTrue(r.getURI().getQuery().contains("ID_EXPEDIENTE = 123"));
              assertFalse(r.getURI().getQuery().contains("geometry="));
            })
        .andRespond(
            withSuccess(
                "{\"features\":[{\"attributes\":{\"ID_EXPEDIENTE\":123,\"NOMBRE_PROYECTO\":\"EIA\"},\"geometry\":null}]}",
                MediaType.APPLICATION_JSON));
    assertEquals("EIA", service.obtenerEia("123").get("tipo"));
    mockServer.verify();
    assertThrows(IllegalArgumentException.class, () -> service.obtenerEia("123 OR 1=1"));
  }

  @Test
  void rechazaProyectoQueYaNoEstaEnCapaEia() {
    mockServer
        .expect(r -> {})
        .andRespond(withSuccess("{\"features\":[]}", MediaType.APPLICATION_JSON));
    assertThrows(IllegalArgumentException.class, () -> service.obtenerEia("456"));
    mockServer.verify();
  }

  private final RestClient.Builder builder =
      RestClient.builder().baseUrl(SeiaApiConfig.URL_BASE_SEIA);
  private final MockRestServiceServer mockServer = MockRestServiceServer.bindTo(builder).build();
  private final ProyectoSeiaService service = new ProyectoSeiaService(builder.build());

  @Test
  void encuentraCandidatosDdpEnDiaYEiaConLosFiltrosSolicitados() {
    LocalDate desde = LocalDate.of(2025, 4, 1);
    mockServer.expect(r -> {
      assertTrue(r.getURI().getPath().endsWith("/2/query"));
      String consulta = r.getURI().getQuery();
      assertTrue(consulta.contains("LETRA_TIPOLOGIA = 'b.1'"));
      assertTrue(consulta.contains("ESTADO_EVALUACION IN ('Aprobado','En Calificación')"));
      assertTrue(consulta.contains("FECHA_PRESENTACION >= TIMESTAMP '2025-04-01 00:00:00'"));
      assertTrue(consulta.contains("returnGeometry=false"));
    }).andRespond(withSuccess("""
        {"features":[null,{"attributes":null},
         {"attributes":{"NOMBRE_PROYECTO":"Sin ID","ESTADO_EVALUACION":"Aprobado"}},
         {"attributes":{"ID_EXPEDIENTE":456,"ESTADO_EVALUACION":"Aprobado"}},
         {"attributes":{"ID_EXPEDIENTE":789,"NOMBRE_PROYECTO":"Sin estado"}},
         {"attributes":{"ID_EXPEDIENTE":999,"NOMBRE_PROYECTO":"Rechazado","ESTADO_EVALUACION":"Rechazado"}},
         {"attributes":{"ID_EXPEDIENTE":2162942393,"NOMBRE_PROYECTO":"Línea","ESTADO_EVALUACION":"Aprobado"}}]}
        """, MediaType.APPLICATION_JSON));
    mockServer.expect(r -> assertTrue(r.getURI().getPath().endsWith("/1/query")))
        .andRespond(withSuccess("""
            {"features":[{"attributes":{"ID_EXPEDIENTE":222,"NOMBRE_PROYECTO":"Central",
            "ESTADO_EVALUACION":"En Calificación"}}]}
            """, MediaType.APPLICATION_JSON));

    assertEquals(List.of(
            new ProyectoSeiaService.CandidatoDdp("2162942393", "Línea", "DIA", "Aprobado"),
            new ProyectoSeiaService.CandidatoDdp("222", "Central", "EIA", "En Calificación")),
        service.candidatosDdp("b.1", desde, 5));
    assertThrows(IllegalArgumentException.class, () -> service.candidatosDdp("b", desde, 5));
    mockServer.verify();
  }

  @Test
  void consultaDiaYRetornaProyectos() {
    mockServer
        .expect(
            request -> {
              String url = request.getURI().toString();
              assertTrue(url.contains("/2/query?"));
              assertTrue(url.contains("geometry="));
              assertTrue(url.contains("geometryType=esriGeometryEnvelope"));
              assertTrue(url.contains("returnGeometry=true"));
              assertTrue(url.contains("outSR=4326"));
              assertTrue(
                  request
                      .getURI()
                      .getQuery()
                      .contains("ESTADO_EVALUACION IN ('Aprobado', 'En Calificación')"));
            })
        .andRespond(
            withSuccess(
                """
                {"features":[{"attributes":{"NOMBRE_PROYECTO":"Ejemplo DIA"},
                "geometry":{"x":-70.65,"y":-33.45}}],"exceededTransferLimit":false}
                """,
                MediaType.APPLICATION_JSON));

    Map<String, Object> respuesta = service.buscarEnArea(-70.75, -33.55, -70.55, -33.35, "DIA", 10);
    assertEquals(1, respuesta.get("total_obtenidos"));
    List<?> proyectos = (List<?>) respuesta.get("proyectos");
    assertEquals("DIA", ((Map<?, ?>) proyectos.get(0)).get("tipo"));
    mockServer.verify();
  }

  @Test
  void consultaTodosCombinaDiaYEia() {
    mockServer
        .expect(request -> assertTrue(request.getURI().getPath().endsWith("/2/query")))
        .andRespond(withSuccess("{\"features\":[]}", MediaType.APPLICATION_JSON));
    mockServer
        .expect(request -> assertTrue(request.getURI().getPath().endsWith("/1/query")))
        .andRespond(
            withSuccess(
                "{\"features\":[{\"attributes\":{\"NOMBRE_PROYECTO\":\"EIA de prueba\"}}]}",
                MediaType.APPLICATION_JSON));
    Map<String, Object> respuesta =
        service.buscarEnArea(-70.75, -33.55, -70.55, -33.35, "TODOS", 10);
    assertEquals(1, respuesta.get("total_obtenidos"));
    assertEquals(2, ((List<?>) respuesta.get("capas")).size());
    mockServer.verify();
  }

  @Test
  void rechazaErrorDeArcgisAunqueSeaHttp200() {
    mockServer
        .expect(request -> {})
        .andRespond(
            withSuccess(
                "{\"error\":{\"code\":400,\"message\":\"Parámetro inválido\"}}",
                MediaType.APPLICATION_JSON));
    assertThrows(
        ResponseStatusException.class,
        () -> service.buscarEnArea(-70.75, -33.55, -70.55, -33.35, "DIA", 10));
    mockServer.verify();
  }

  @Test
  void paginaConservaEvaluacionesDistintasConMismoNombreEIdsGrandes() {
    mockServer
        .expect(request -> assertTrue(request.getURI().toString().contains("resultOffset=0")))
        .andRespond(
            withSuccess(
                "{\"features\":[{\"attributes\":{\"OBJECTID\":1,\"ID_EXPEDIENTE\":2162942393,\"NOMBRE_PROYECTO\":\"Clínica\"}}],\"exceededTransferLimit\":true}",
                MediaType.APPLICATION_JSON));
    mockServer
        .expect(request -> assertTrue(request.getURI().toString().contains("resultOffset=1")))
        .andRespond(
            withSuccess(
                "{\"features\":[{\"attributes\":{\"OBJECTID\":2,\"ID_EXPEDIENTE\":2132014586,\"NOMBRE_PROYECTO\":\"Clínica\"}}],\"exceededTransferLimit\":false}",
                MediaType.APPLICATION_JSON));
    mockServer
        .expect(request -> assertTrue(request.getURI().getPath().endsWith("/1/query")))
        .andRespond(withSuccess("{\"features\":[]}", MediaType.APPLICATION_JSON));
    var result = service.buscarCompleta(-70.64, -33.45, -70.62, -33.42);
    assertEquals(2, ((List<?>) result.get("proyectos")).size());
    mockServer.verify();
  }

  @Test
  void validaParametrosAntesDeConsultarElServicio() {
    ProyectoSeiaController controller = new ProyectoSeiaController(service);
    assertThrows(
        ResponseStatusException.class,
        () -> controller.buscarEnArea(-70.55, -33.55, -70.75, -33.35, "DIA", 10));
    assertThrows(
        ResponseStatusException.class,
        () -> controller.buscarEnArea(-70.75, -33.55, -70.55, -33.35, "ERROR", 10));
    assertThrows(
        ResponseStatusException.class,
        () -> controller.buscarEnArea(-70.75, -33.55, -70.55, -33.35, "DIA", 1000));
  }

  @Test
  void filtraRegionYAnioEnAmbasCapasAntesDeLimitarSinRecorteGeografico() {
    for (String layer : List.of("2", "1")) {
      mockServer
          .expect(
              request -> {
                assertTrue(request.getURI().getPath().endsWith("/" + layer + "/query"));
                String query = request.getURI().getQuery();
                assertTrue(query.contains("ESTADO_EVALUACION IN ('Aprobado', 'En Calificación')"));
                assertTrue(query.contains("REGION = 'RM'"));
                assertTrue(query.contains("FECHA_PRESENTACION >= TIMESTAMP '2020-01-01 00:00:00'"));
                assertTrue(query.contains("FECHA_PRESENTACION < TIMESTAMP '2021-01-01 00:00:00'"));
                assertFalse(query.contains("FECHA_CALIFICACION"));
                assertFalse(query.contains("geometry="));
                assertTrue(query.contains("resultRecordCount=1"));
              })
          .andRespond(withSuccess("{\"features\":[]}", MediaType.APPLICATION_JSON));
    }
    var result = service.buscar(null, null, null, null, "TODOS", 1, " rm ", 2020);
    assertNull(result.get("area"));
    assertEquals("RM", ((Map<?, ?>) result.get("filtros")).get("region"));
    assertEquals(2020, ((Map<?, ?>) result.get("filtros")).get("anio"));
    assertEquals(
        List.of("Aprobado", "En Calificación"), ((Map<?, ?>) result.get("filtros")).get("estados"));
    mockServer.verify();
  }

  @Test
  void combinaAreaConRegionSinObligarAnioYConservaAtributos() {
    mockServer
        .expect(
            request -> {
              String query = request.getURI().getQuery();
              assertTrue(query.contains("REGION = 'V'"));
              assertTrue(query.contains("geometry=-72.0,-34.0,-70.0,-32.0"));
              assertFalse(query.contains("FECHA_PRESENTACION"));
            })
        .andRespond(
            withSuccess(
                """
{"features":[{"attributes":{"ID_EXPEDIENTE":2162942393,"REGION":"V","FECHA_PRESENTACION":null}}]}
""",
                MediaType.APPLICATION_JSON));
    var result = service.buscar(-72d, -34d, -70d, -32d, "DIA", 10, "V", null);
    assertNotNull(result.get("area"));
    assertEquals(1, result.get("total_obtenidos"));
    var p = (Map<?, ?>) ((List<?>) result.get("proyectos")).get(0);
    assertTrue(((Map<?, ?>) p.get("attributes")).containsKey("FECHA_PRESENTACION"));
    mockServer.verify();
  }

  @Test
  void permiteTodasLasRegionesConAnioEInterregionalExplicita() {
    assertEquals("Interregional", ProyectoSeiaFiltros.region("interregional"));
    assertTrue(
        ProyectoSeiaFiltros.where(null, 2024)
            .startsWith(
                "ESTADO_EVALUACION IN ('Aprobado', 'En Calificación') AND FECHA_PRESENTACION"));
    assertEquals(
        "ESTADO_EVALUACION IN ('Aprobado', 'En Calificación') AND REGION = 'Interregional'",
        ProyectoSeiaFiltros.where("Interregional", null));
    assertEquals(17, ProyectoSeiaFiltros.REGIONES.size());
  }

  @Test
  void rechazaRegionInyectadaAnioFueraDeRangoYAreaParcialAntesDeConsultar() {
    var controller = new ProyectoSeiaController(service);
    assertThrows(
        ResponseStatusException.class,
        () -> controller.buscar("RM' OR 1=1--", 2020, null, null, null, null, "DIA", 10));
    assertThrows(
        ResponseStatusException.class,
        () -> controller.buscar("RM", 1989, null, null, null, null, "DIA", 10));
    assertThrows(
        ResponseStatusException.class,
        () ->
            controller.buscar(
                "RM", ProyectoSeiaFiltros.anioMaximo() + 1, null, null, null, null, "DIA", 10));
    assertThrows(
        ResponseStatusException.class,
        () -> controller.buscar("RM", null, -70d, null, null, null, "DIA", 10));
    mockServer.verify();
  }

  @Test
  void buscaPorNombreSinRegionAnioNiAreaYPaginaAntesDelLimite() {
    mockServer
        .expect(
            request -> {
              String query = request.getURI().getQuery();
              assertTrue(query.contains("ESTADO_EVALUACION IN ('Aprobado', 'En Calificación')"));
              assertTrue(query.contains("UPPER(NOMBRE_PROYECTO) LIKE '%CL___C_%' ESCAPE '!'"));
              assertFalse(query.contains("REGION ="));
              assertFalse(query.contains("geometry="));
              assertTrue(query.contains("resultOffset=0"));
            })
        .andRespond(
            withSuccess(
                """
{"features":[{"attributes":{"OBJECTID":1,"NOMBRE_PROYECTO":"CLONACA"}}],"exceededTransferLimit":true}
""",
                MediaType.APPLICATION_JSON));
    mockServer
        .expect(request -> assertTrue(request.getURI().getQuery().contains("resultOffset=1")))
        .andRespond(
            withSuccess(
                """
{"features":[{"attributes":{"OBJECTID":2,"NOMBRE_PROYECTO":"Ampliación Clínica Santa María"}}]}
""",
                MediaType.APPLICATION_JSON));
    var result = service.buscar(null, null, null, null, "DIA", 1, null, null, "clinica");
    assertEquals(1, result.get("total_obtenidos"));
    var p = (Map<?, ?>) ((List<?>) result.get("proyectos")).get(0);
    assertEquals(
        "Ampliación Clínica Santa María", ((Map<?, ?>) p.get("attributes")).get("NOMBRE_PROYECTO"));
    assertNull(result.get("area"));
    mockServer.verify();
  }

  @Test
  void nombreCombinaRegionYAnioConEscapadoLiteralDeComillasYComodines() {
    String where = ProyectoSeiaFiltros.where("RM", 2024, "O'Higgins 50%_!");
    assertTrue(where.contains("REGION = 'RM'"));
    assertTrue(where.contains("FECHA_PRESENTACION >="));
    assertTrue(where.contains("%_''H_GG__S%"));
    assertTrue(where.contains("%50!%!_!!%"));
    assertTrue(ProyectoSeiaFiltros.coincideNombre("Clínica Santa María", "maria CLINICA"));
    assertTrue(ProyectoSeiaFiltros.coincideNombre("Peña Blanca", "pena"));
    assertFalse(ProyectoSeiaFiltros.coincideNombre("CLONACA", "clinica"));
    assertFalse(ProyectoSeiaFiltros.coincideNombre("Edificio 500", "50%"));
    assertNull(ProyectoSeiaFiltros.nombre("   "));
  }

  @Test
  void rechazaNombreExcesivoYNoEjecutaConsultasPorNombreInvalido() {
    var controller = new ProyectoSeiaController(service);
    assertThrows(
        ResponseStatusException.class,
        () -> controller.buscar(null, null, null, null, null, null, "DIA", 10, "a".repeat(151)));
    mockServer.verify();
  }

  @Test
  void restringeEstadosAunqueNoSeIndiquenOtrosFiltros() {
    assertEquals(
        "ESTADO_EVALUACION IN ('Aprobado', 'En Calificación')",
        ProyectoSeiaFiltros.where(null, null, null));
    assertEquals(
        List.of("Aprobado", "En Calificación"), ProyectoSeiaFiltros.catalogo().get("estados"));
    for (String layer : List.of("2", "1")) {
      mockServer
          .expect(
              request -> {
                assertTrue(request.getURI().getPath().endsWith("/" + layer + "/query"));
                assertTrue(
                    request
                        .getURI()
                        .getQuery()
                        .contains("where=ESTADO_EVALUACION IN ('Aprobado', 'En Calificación')"));
                assertTrue(request.getURI().getQuery().contains("resultRecordCount=10"));
              })
          .andRespond(withSuccess("{\"features\":[]}", MediaType.APPLICATION_JSON));
    }
    assertEquals(
        0, service.buscar(null, null, null, null, "TODOS", 10, null, null).get("total_obtenidos"));
    mockServer.verify();
  }
}

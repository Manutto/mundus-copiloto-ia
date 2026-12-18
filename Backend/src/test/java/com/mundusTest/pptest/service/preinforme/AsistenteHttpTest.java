package com.mundusTest.pptest.service.preinforme;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.LinkedBlockingQueue;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class AsistenteHttpTest {
    @Test
    void enviaDatosYComparablesYConservaElContratoBasico() throws Exception {
        var solicitudes = new LinkedBlockingQueue<String>();
        var servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        servidor.createContext("/llm/redactar-seccion", intercambio -> {
            solicitudes.add(new String(intercambio.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] respuesta = """
                    {"codigo":"1.7.1","titulo":"Obras","estado":"PARCIAL","texto":"Borrador",
                     "faltantes":[],"evidencias":[],"metadatos":{"modelo":"prueba","usoRespaldo":false,"tokensEntrada":2,
                     "tokensSalida":0,"latenciaMs":0,"evidenciasDescartadas":0}}
                    """.getBytes(StandardCharsets.UTF_8);
            intercambio.getResponseHeaders().add("Content-Type", "application/json");
            intercambio.sendResponseHeaders(200, respuesta.length);
            try (var salida = intercambio.getResponseBody()) {
                salida.write(respuesta);
            }
        });
        servidor.start();
        try {
            var asistente = new AsistenteHttp("http://127.0.0.1:" + servidor.getAddress().getPort());
            var mapper = JsonMapper.builder().build();
            var borrador = asistente.redactar("1.7.1", "Obras", "obra de captación",
                    Map.of("superficie_total", "41 ha"), "EIA", "Proyecto",
                    List.of(new AsistentePort.Pendiente("plano", "Plano general", "Titular")),
                    new AsistentePort.ComparableDdp("Proyecto evaluado", "c", "Hidroeléctrica"));
            var solicitud = mapper.readTree(solicitudes.remove());
            assertEquals("EIA", solicitud.path("tipoIngreso").asString());
            assertEquals("superficie total: 41 ha", solicitud.path("datosSdi").asString());
            assertEquals("obra de captación", solicitud.path("comparables").path("consulta").asString());
            assertEquals("c", solicitud.path("comparables").path("tipologia").asString());
            assertEquals("plano", solicitud.path("camposPendientes").get(0).path("codigo").asString());
            assertEquals("Borrador", borrador.texto());
            assertEquals("asistente-http", asistente.versionAgente());

            asistente.redactar("1.7.1", "Obras", "consulta", Map.of());
            var basica = mapper.readTree(solicitudes.remove());
            assertEquals("DIA", basica.path("tipoIngreso").asString());
            assertFalse(basica.has("comparables"));
        } finally {
            servidor.stop(0);
        }
    }
}

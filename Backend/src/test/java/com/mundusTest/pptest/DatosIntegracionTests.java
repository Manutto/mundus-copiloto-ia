package com.mundusTest.pptest;

import static org.junit.jupiter.api.Assertions.*;

import com.mundusTest.pptest.dto.DocumentoDescargadoDTO;
import com.mundusTest.pptest.repository.datos.DatosRepositorio;
import com.mundusTest.pptest.service.datos.DatosCorpusService;
import com.mundusTest.pptest.service.datos.DatosExportacion;
import com.mundusTest.pptest.service.guias.SeaTextoPreparador;
import com.mundusTest.pptest.support.datos.ExpedienteParser;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(properties = "sea.guias.programacion-habilitada=false")
class DatosIntegracionTests {
  @Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;
  @Autowired DatosRepositorio repo;
  @Autowired DatosExportacion exportacion;
  @Autowired DatosCorpusService corpus;

  @Test
  @Transactional
  @SuppressWarnings("unchecked")
  void versionaOriginalConservaEvidenciaYExportaJSONNativo() {
    String project =
        repo.proyecto(
            Map.of(
                "tipo",
                "DIA",
                "attributes",
                Map.of(
                    "ID_EXPEDIENTE",
                    2162942393L,
                    "NOMBRE_PROYECTO",
                    "Prueba Clínica",
                    "ESTADO_EVALUACION",
                    "Desistido",
                    "URL_EXPEDIENTE",
                    "https://seia.sea.gob.cl/expediente/expediente.php?id_expediente=2162942393"),
                "geometry",
                Map.of("x", -70.628, "y", -33.432)));
    assertEquals("2162942393", project);
    long doc =
        repo.documento(
            project,
            new ExpedienteParser.Enlace(
                "https://seia.sea.gob.cl/archivos/prueba.pdf",
                "Anexo PAS 140",
                "PAS",
                100,
                Map.of("fuente", "SEIA")));
    byte[] original = "%PDF-original-prueba".getBytes(StandardCharsets.UTF_8);
    var response =
        new DocumentoDescargadoDTO(
            "https://seia.sea.gob.cl/archivos/prueba.pdf", "application/pdf", original);
    long version = repo.version(doc, response, null, null);
    assertEquals(version, repo.version(doc, response, null, null));
    String text = "No aplica el PAS 140 conforme al D.S. 40/2012.";
    Map<String, Object> result =
        new LinkedHashMap<>(
            Map.of(
                "sha256_pdf",
                DatosRepositorio.hash(original),
                "algoritmo",
                "prueba",
                "paginas",
                List.of(
                    Map.of(
                        "pagina_pdf",
                        1,
                        "metodo",
                        "NATIVO",
                        "bloques",
                        List.of(
                            Map.of(
                                "id",
                                "p1-b1",
                                "texto",
                                text,
                                "sha256_texto",
                                SeaTextoPreparador.sha256(text))))),
                "resumen",
                Map.of("paginas", 1)));
    result.put("desde", 1);
    result.put("hasta", 1);
    result.put("total_paginas_pdf", 1);
    result.put("cobertura_completa", true);
    result.put(
        "fragmentos",
        List.of(
            Map.of(
                "bloque_id",
                "p1-b1",
                "pagina_pdf",
                1,
                "offset_inicio",
                0,
                "offset_fin",
                text.length(),
                "texto",
                text,
                "sha256_texto",
                SeaTextoPreparador.sha256(text))));
    var params = new TreeMap<String, Object>(Map.of("desde", 1, "hasta", 1, "ocr", false));
    var first =
        repo.guardarPreparacion("EXPEDIENTE", String.valueOf(version), original, params, result);
    assertEquals(
        first.get("preparacion_id"),
        repo.guardarPreparacion("EXPEDIENTE", String.valueOf(version), original, params, result)
            .get("preparacion_id"));
    var evidence = repo.permisos(project);
    assertEquals(1, evidence.size());
    var e = evidence.get(0);
    assertEquals("NO_DETERMINADO", e.get("estado"));
    assertEquals(false, e.get("validado_humano"));
    assertEquals(
        text.substring(
            ((Number) e.get("offset_inicio")).intValue(),
            ((Number) e.get("offset_fin")).intValue()),
        e.get("cita"));
    assertArrayEquals(
        original,
        jdbc.queryForObject(
            "SELECT contenido FROM datos_documento_version WHERE id=?", byte[].class, version));
    var exported = exportacion.proyecto(project);
    assertFalse((Boolean) ((Map<?, ?>) exported.get("calidad")).get("validado_para_llm"));
    assertInstanceOf(Map.class, repo.proyectos().get(0).get("atributos"));
    String serialized = repo.json(exported);
    assertTrue(serialized.contains("NO_DETERMINADO"));
    assertFalse(serialized.contains("PGobject"));
    var portable = corpus.exportar(project);
    assertEquals(1, ((List<?>) portable.get("fragmentos")).size());
    assertEquals(
        true,
        ((Map<?, ?>) ((List<?>) portable.get("cobertura_pdf")).get(0))
            .get("cobertura_paginas_completa"));
    assertEquals("PDF", repo.documentos(project).get(0).get("formato"));
    long waiting =
        repo.documento(
            project,
            new ExpedienteParser.Enlace(
                "https://snifa.sma.gob.cl/General/Descargar/1",
                "Ejemplo fuente",
                "ANTECEDENTE",
                10,
                Map.of()));
    jdbc.update(
        "INSERT INTO datos_fuente_espera(host,reintentar_desde,motivo)"
            + " VALUES('snifa.sma.gob.cl',NOW()+interval '15 minutes','Prueba') ON CONFLICT(host)"
            + " DO UPDATE SET reintentar_desde=excluded.reintentar_desde");
    assertTrue(repo.pendientes(project, 40, "SNIFA").isEmpty());
    jdbc.update(
        "UPDATE datos_fuente_espera SET reintentar_desde=NOW()-interval '1 minute' WHERE"
            + " host='snifa.sma.gob.cl'");
    assertTrue(
        repo.pendientes(project, 40, "SNIFA").stream()
            .anyMatch(d -> ((Number) d.get("id")).longValue() == waiting));
    jdbc.update("UPDATE datos_permiso_evidencia SET cita='CORRUPTA' WHERE version_id=?", version);
    assertThrows(IllegalStateException.class, () -> exportacion.proyecto(project));
    result.put("sha256_pdf", "0".repeat(64));
    assertThrows(
        IllegalStateException.class,
        () ->
            repo.guardarPreparacion(
                "EXPEDIENTE", String.valueOf(version), original, params, result));
  }
}

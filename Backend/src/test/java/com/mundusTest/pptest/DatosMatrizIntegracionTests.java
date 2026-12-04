package com.mundusTest.pptest;

import static org.junit.jupiter.api.Assertions.*;

import com.mundusTest.pptest.dto.DocumentoDescargadoDTO;
import com.mundusTest.pptest.repository.datos.DatosRepositorio;
import com.mundusTest.pptest.service.datos.DatosMatrizService;
import com.mundusTest.pptest.support.datos.ExpedienteParser;
import com.mundusTest.pptest.support.datos.PermisoExtractor;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(properties = "sea.guias.programacion-habilitada=false")
class DatosMatrizIntegracionTests {
  @Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;
  @Autowired DatosRepositorio repo;
  @Autowired DatosMatrizService matrices;

  @Test
  @Transactional
  @SuppressWarnings("unchecked")
  void relacionaProyectoGuiaYCapituloLiteralSinInferirOtorgamiento() {

    jdbc.update(
        "INSERT INTO"
            + " sea_documento(tipo_documento,id_documento,nombre,vigencia,anio_publicacion,datos_json,sha256_registro)"
            + " VALUES('GUIA',9001,'Guía trámite PAS del artículo 140 del Reglamento del"
            + " SEIA','Vigente',2024,'{}',repeat('a',64))");
    byte[] pdf = "%PDF-guia-prueba".getBytes(StandardCharsets.UTF_8);
    long guideVersion =
        Objects.requireNonNull(
            jdbc.queryForObject(
                "INSERT INTO"
                    + " sea_pdf_version(tipo_documento,id_documento,url_pdf,sha256_pdf,pdf_original,bytes_pdf,numero_paginas,paginas_sin_texto,caracteres,datos_json)"
                    + " VALUES('GUIA',9001,'https://sea.gob.cl/guia.pdf',?,?,?,7,0,80,'{}')"
                    + " RETURNING id",
                Long.class,
                DatosRepositorio.hash(pdf),
                pdf,
                pdf.length));
    for (int i = 1; i <= 7; i++) {
      String text =
          i == 6
              ? "6. CONTENIDOS TÉCNICOS Y FORMALES\n"
                    + "D.S. 40/2012\n"
                    + "a) Descripción y planos del sitio, cuando corresponda.\n"
              : i == 7 ? "7. OTORGAMIENTO DEL PAS\nRevisión de antecedentes." : "Página " + i;
      jdbc.update(
          "INSERT INTO"
              + " sea_pagina_preparada(version_id,pagina,texto_limpio,sha256_texto_original,caracteres)"
              + " VALUES(?,?,?,repeat('b',64),?)",
          guideVersion,
          i,
          text,
          text.length());
    }
    String project =
        repo.proyecto(
            Map.of(
                "tipo",
                "DIA",
                "attributes",
                Map.of(
                    "ID_EXPEDIENTE",
                    999999L,
                    "NOMBRE_PROYECTO",
                    "Proyecto prueba",
                    "ESTADO_EVALUACION",
                    "Aprobado",
                    "URL_EXPEDIENTE",
                    "https://seia.sea.gob.cl/x"),
                "geometry",
                Map.of("x", -70.63, "y", -33.43)));
    long doc =
        repo.documento(
            project,
            new ExpedienteParser.Enlace(
                "https://seia.sea.gob.cl/prueba.html", "ICE proyecto", "ICE", 80, Map.of()));
    String text =
        "Según D.S. 40/2012 se pronunció conforme respecto del PAS 140; quedan antecedentes"
            + " sectoriales por revisar.";
    long version =
        repo.version(
            doc,
            new DocumentoDescargadoDTO(
                "https://seia.sea.gob.cl/prueba.html",
                "text/html",
                text.getBytes(StandardCharsets.UTF_8)),
            text,
            Map.of("texto", text));
    for (var e : new PermisoExtractor().extraer(text))
      repo.evidencia(version, 0, "html.texto", e, "MENCION_HTML");
    matrices.preparar();
    var result = matrices.obtener(project);
    assertEquals(false, result.get("llm_conectada"));
    assertEquals(false, result.get("actualizacion_pendiente"));
    var row = ((List<Map<String, Object>>) result.get("permisos")).get(0);
    assertEquals("NO_DETERMINADO", row.get("estado_permiso"));
    var reference = ((List<Map<String, Object>>) row.get("guias_referencia")).get(0);
    assertEquals("COINCIDE_REGLAMENTO_EXPLICITO", reference.get("compatibilidad_normativa"));
    var guide = (Map<String, Object>) reference.get("guia");
    assertTrue(guide.get("advertencia_temporal").toString().contains("histórico"));
    var section = ((List<Map<String, Object>>) guide.get("secciones")).get(0);
    assertEquals("CONTENIDOS_TECNICOS_FORMALES", section.get("categoria"));
    assertTrue(section.toString().contains("cuando corresponda"));
    jdbc.update("UPDATE datos_documento SET estado='ERROR' WHERE id=?", doc);
    assertEquals(true, matrices.obtener(project).get("actualizacion_pendiente"));
    jdbc.update(
        "UPDATE sea_pagina_preparada SET texto_limpio='ALTERADO' WHERE version_id=? AND pagina=6",
        guideVersion);
    assertThrows(
        IllegalStateException.class,
        () -> matrices.guia(((Number) reference.get("guia_pas_id")).longValue()));
  }
}

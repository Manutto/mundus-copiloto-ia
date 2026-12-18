package com.mundusTest.pptest.support;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mundusTest.pptest.dto.mundus.CampoSdiDTO;
import com.mundusTest.pptest.dto.mundus.ProyectoSdiDTO;
import com.mundusTest.pptest.dto.mundus.TipologiaDTO;
import com.mundusTest.pptest.dto.preinforme.FaltanteDTO;
import com.mundusTest.pptest.dto.preinforme.FuenteRevisionDTO;
import com.mundusTest.pptest.dto.preinforme.MetadatosDTO;
import com.mundusTest.pptest.dto.preinforme.PreinformeDTO;
import com.mundusTest.pptest.dto.preinforme.SeccionEstructuraDTO;
import com.mundusTest.pptest.dto.preinforme.SeccionGeneradaDTO;
import java.io.ByteArrayInputStream;
import java.time.LocalDate;
import java.util.List;

import com.mundusTest.pptest.support.preinforme.GeneradorDocx;
import com.mundusTest.pptest.support.preinforme.GeneradorExcelFaltantes;
import com.mundusTest.pptest.support.preinforme.RedaccionFormulario;
import com.mundusTest.pptest.support.mundus.CatalogoSdi;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class GeneradoresPreinformeTests {

    private final ProyectoSdiDTO proyecto =
            new ProyectoSdiDTO(
                    1L, 1, "CREACION", "tester", null, "LAT de prueba", "DIA",
                    new TipologiaDTO("b", "Líneas de transmisión"),
                    List.of("Biobío"), List.of("Comuna"), List.of(),
                    List.of(
                            new CampoSdiDTO("vida_util", "1.3.6", "PENDIENTE", null, "años", "Titular",
                                    LocalDate.of(2026, 12, 10), "Definir la vida útil")));

    private final PreinformeDTO preinforme =
            new PreinformeDTO(1L, 1L, 1, 1, "COMPLETO", 1, 1,
                    List.of(
                            new SeccionGeneradaDTO("1.3.6", "Vida útil", "SIN_INFORMACION",
                                    "[PENDIENTE: vida útil]",
                                    List.of(new FaltanteDTO("Vida útil total", "Se exige para el cierre", "Duración del cierre", "Titular")),
                                    List.of(), new MetadatosDTO("mock", false, 10, 5, 100, 0))));

    @Test
    void wordTrazaElAvisoReferencialYLaSeccion() throws Exception {
        byte[] bytes = new GeneradorDocx().generar(proyecto, preinforme);
        try (XWPFDocument doc = new XWPFDocument(new ByteArrayInputStream(bytes))) {
            String texto = String.join("\n", doc.getParagraphs().stream().map(p -> p.getText()).toList());
            assertTrue(texto.contains("1.3.6 Vida útil"));
            assertTrue(texto.contains("[PENDIENTE: vida útil]"));
            assertTrue(doc.getHeaderList().get(0).getText().contains("Información referencial"));
        }
    }

    @Test
    void wordConservaSuperficieUnidadEHitosDelFormulario() throws Exception {
        var real = new ProyectoSdiDTO(1L, 1, "CREACION", "tester", null, "Central de prueba", "EIA",
                new TipologiaDTO("c", "Central generadora"), List.of("Biobío"), List.of("Mulchén"), List.of(),
                List.of(new CampoSdiDTO("superficie_total", "1.5.3", "DISPONIBLE", "694.05", "ha",
                                null, null, "Observación interna"),
                        new CampoSdiDTO("fechas_hitos", "1.4.6", "DISPONIBLE",
                                "Inicio de operación: septiembre de 2033.", null, null, null, null),
                        new CampoSdiDTO("plano_general", "1.5.2", "PENDIENTE", null, null,
                                "Titular", LocalDate.of(2027, 1, 15), null)));
        var redactor = new RedaccionFormulario(new CatalogoSdi(JsonMapper.builder().build()));
        var superficie = new SeccionEstructuraDTO("1.5.3", null, "Superficie", null,
                List.of("EIA"), List.of("superficie_total", "plano_general"), "Superficie", List.of(), true);
        var cronograma = new SeccionEstructuraDTO("1.3.8", null, "Cronograma", null,
                List.of("EIA"), List.of("fechas_hitos"), "Cronograma", List.of(), true);
        var secciones = List.of(redactor.redactar(real, superficie, "Superficie").orElseThrow(),
                redactor.redactar(real, cronograma, "Cronograma").orElseThrow());
        var generado = new PreinformeDTO(2L, 1L, 1, 1, "COMPLETO", 2, 2, secciones, "prueba");
        assertEquals("formulario", secciones.get(0).metadatos().modelo());
        try (XWPFDocument doc = new XWPFDocument(new ByteArrayInputStream(new GeneradorDocx().generar(real, generado)))) {
            String texto = String.join("\n", doc.getParagraphs().stream().map(p -> p.getText()).toList());
            assertTrue(texto.contains("Superficie total del proyecto: 694.05 ha"));
            assertTrue(texto.contains("Inicio de operación: septiembre de 2033."));
            assertTrue(texto.contains("[PENDIENTE: Plano general georreferenciado (CAD/KMZ)]"));
        }
    }

    @Test
    void excelUneLosPendientesDeLaSdiYDelLlmSinDuplicar() throws Exception {
        byte[] bytes = new GeneradorExcelFaltantes().generar(proyecto, preinforme);
        try (XSSFWorkbook libro = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            Sheet hoja = libro.getSheetAt(0);
            assertEquals("Sección DdP", hoja.getRow(0).getCell(0).getStringCellValue());
            assertEquals(2, hoja.getLastRowNum()); // 1 de la SDI + 1 del LLM
            assertEquals("2026-12-10", hoja.getRow(1).getCell(5).getStringCellValue());
        }
    }

    @Test
    void documentosIncluyenLasFuentesDeRevision() throws Exception {
        var url = "https://www.sea.gob.cl/documentacion/guias-y-criterios";
        var falta = new FaltanteDTO("Cruce de cauce", "Revisar el plano", "Confirmar las obras", "Consultor",
                List.of(new FuenteRevisionDTO("Guía SEA", "Guía oficial", url)));
        var referencia = new SeccionGeneradaDTO("1.5.1", "Ubicación", "PARCIAL", "Ubicación informada.",
                List.of(falta, new FaltanteDTO("Plano", "Pendiente", "Revisar plano", "Titular")),
                List.of(), new MetadatosDTO("modelo", false, 0, 0, 0, 0));
        var informe = new PreinformeDTO(3L, 1L, 1, 1, "COMPLETO", 1, 1, List.of(referencia));
        try (var doc = new XWPFDocument(new ByteArrayInputStream(new GeneradorDocx().generar(proyecto, informe)))) {
            var texto = String.join("\n", doc.getParagraphs().stream().map(p -> p.getText()).toList());
            assertTrue(texto.contains("Puntos para revisión profesional"));
            assertTrue(texto.contains("1.5.1 · Cruce de cauce"));
            assertTrue(texto.contains("Revisar el plano Confirmar las obras"));
            assertEquals(url, doc.getHyperlinks()[0].getURL());
        }
        var excel = new GeneradorExcelFaltantes(new CatalogoSdi(JsonMapper.builder().build()), JsonMapper.builder().build());
        try (var libro = new XSSFWorkbook(new ByteArrayInputStream(excel.generar(proyecto, informe)))) {
            var fila = libro.getSheetAt(0).getRow(2);
            assertEquals("Confirmar las obras", fila.getCell(6).getStringCellValue());
            assertEquals("Revisión documentada", fila.getCell(7).getStringCellValue());
            assertEquals("Guía oficial — " + url, fila.getCell(8).getStringCellValue());
        }
    }
}

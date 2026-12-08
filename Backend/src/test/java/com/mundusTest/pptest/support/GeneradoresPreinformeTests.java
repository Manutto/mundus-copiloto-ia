package com.mundusTest.pptest.support;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mundusTest.pptest.dto.mundus.CampoSdiDTO;
import com.mundusTest.pptest.dto.mundus.ProyectoSdiDTO;
import com.mundusTest.pptest.dto.mundus.TipologiaDTO;
import com.mundusTest.pptest.dto.preinforme.FaltanteDTO;
import com.mundusTest.pptest.dto.preinforme.MetadatosDTO;
import com.mundusTest.pptest.dto.preinforme.PreinformeDTO;
import com.mundusTest.pptest.dto.preinforme.SeccionGeneradaDTO;
import java.io.ByteArrayInputStream;
import java.time.LocalDate;
import java.util.List;

import com.mundusTest.pptest.support.preinforme.GeneradorDocx;
import com.mundusTest.pptest.support.preinforme.GeneradorExcelFaltantes;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.Test;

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
    void excelUneLosPendientesDeLaSdiYDelLlmSinDuplicar() throws Exception {
        byte[] bytes = new GeneradorExcelFaltantes().generar(proyecto, preinforme);
        try (XSSFWorkbook libro = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            Sheet hoja = libro.getSheetAt(0);
            assertEquals("Sección DdP", hoja.getRow(0).getCell(0).getStringCellValue());
            assertEquals(2, hoja.getLastRowNum()); // 1 de la SDI + 1 del LLM
            assertEquals("2026-12-10", hoja.getRow(1).getCell(5).getStringCellValue());
        }
    }
}


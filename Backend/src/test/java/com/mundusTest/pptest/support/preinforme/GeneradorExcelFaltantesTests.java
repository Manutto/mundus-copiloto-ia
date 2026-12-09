package com.mundusTest.pptest.support.preinforme;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.mundusTest.pptest.dto.mundus.CampoSdiDTO;
import com.mundusTest.pptest.dto.mundus.ProyectoSdiDTO;
import com.mundusTest.pptest.dto.preinforme.FaltanteDTO;
import com.mundusTest.pptest.dto.preinforme.MetadatosDTO;
import com.mundusTest.pptest.dto.preinforme.PreinformeDTO;
import com.mundusTest.pptest.dto.preinforme.SeccionGeneradaDTO;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

class GeneradorExcelFaltantesTests {

    private static ProyectoSdiDTO proyecto(CampoSdiDTO... campos) {
        return new ProyectoSdiDTO(null, null, null, null, null, "Proyecto", "DIA", null,
                List.of("Región"), List.of("Comuna"), List.of(), Arrays.asList(campos));
    }

    private static CampoSdiDTO campo(String codigo, String seccion, String estado,
                                     String obs, String resp, LocalDate fecha) {
        return new CampoSdiDTO(codigo, seccion, estado, null, null, resp, fecha, obs);
    }

    private static SeccionGeneradaDTO seccion(String codigo, FaltanteDTO... faltantes) {
        return new SeccionGeneradaDTO(codigo, "Titulo", "SIN_INFORMACION", "texto",
                List.of(faltantes), List.of(), new MetadatosDTO("mock", false, 1200, 400, 150, 0));
    }

    private static PreinformeDTO preinforme(SeccionGeneradaDTO... secciones) {
        PreinformeDTO p = mock(PreinformeDTO.class);
        when(p.secciones()).thenReturn(List.of(secciones));
        return p;
    }

    private static Sheet hoja(byte[] bytes) throws IOException {
        return new XSSFWorkbook(new ByteArrayInputStream(bytes)).getSheetAt(0);
    }

    private static String celda(Sheet hoja, int fila, int col) {
        Row r = hoja.getRow(fila);
        return r.getCell(col).getStringCellValue();
    }

    @Test
    void encabezadosConTildeYSoloCamposPendientes() throws IOException {
        var generador = new GeneradorExcelFaltantes(
                Map.of("monto_inversion", "Monto estimado de la inversión", "vacia", " "));
        byte[] xlsx = generador.generar(proyecto(
                        campo("monto_inversion", "1.3.5", "PENDIENTE", "Falta", "Titular", LocalDate.of(2026, 12, 10)),
                        campo("vacia", null, "PENDIENTE", null, null, null),
                        campo("sin_etiqueta", "1.3.5", "PENDIENTE", null, null, null),
                        campo("ya_esta", "1.3.5", "DISPONIBLE", null, null, null),
                        null,
                        campo("monto_inversion", "1.3.5", "PENDIENTE", "Repetido", null, null)),
                preinforme());
        Sheet h = hoja(xlsx);

        assertEquals("Sección DdP", celda(h, 0, 0));
        assertEquals("Observación o decisión dependiente", celda(h, 0, 3));
        assertEquals(3, h.getLastRowNum());
        assertEquals("Monto estimado de la inversión", celda(h, 1, 1));
        assertEquals("Pendiente", celda(h, 1, 2));
        assertEquals("Titular", celda(h, 1, 4));
        assertEquals("2026-12-10", celda(h, 1, 5));
        assertEquals("-", celda(h, 2, 0));
        assertEquals("Vacia", celda(h, 2, 1));
        assertEquals("", celda(h, 2, 3));
        assertEquals("", celda(h, 2, 5));
        assertEquals("Sin etiqueta", celda(h, 3, 1));
    }

    @Test
    void faltantesDelAsistenteHeredanResponsableYPlazo() throws IOException {
        var generador = new GeneradorExcelFaltantes(Map.of("partes", "Partes, obras y acciones"));
        byte[] xlsx = generador.generar(
                proyecto(campo("partes", "1.7.1", "PENDIENTE", null, "Titular", LocalDate.of(2026, 12, 15))),
                preinforme(
                        seccion("1.7.1",
                                new FaltanteDTO("Partes, obras y acciones", "Repetido", "x", "Titular"),
                                new FaltanteDTO("Cronograma", "No informado", "Definir cronograma", ""),
                                new FaltanteDTO("Residuos", "Falta", null, "Consultor")),
                        seccion("1.9.9", new FaltanteDTO("Otro", "m", " ", null))));
        Sheet h = hoja(xlsx);

        assertEquals(4, h.getLastRowNum());
        assertEquals("No informado Decisión que depende de este dato: Definir cronograma", celda(h, 2, 3));
        assertEquals("Titular", celda(h, 2, 4));
        assertEquals("2026-12-15", celda(h, 2, 5));
        assertEquals("Falta", celda(h, 3, 3));
        assertEquals("Consultor", celda(h, 3, 4));
        assertEquals("m", celda(h, 4, 3));
        assertEquals("", celda(h, 4, 4));
        assertEquals("", celda(h, 4, 5));
    }

    @Test
    void constructorSinCatalogoYHumanizar() throws IOException {
        byte[] xlsx = new GeneradorExcelFaltantes().generar(
                proyecto(campo("monto_total", "1.3.5", "PENDIENTE", null, null, null)), preinforme());

        assertEquals("Monto total", celda(hoja(xlsx), 1, 1));
        assertEquals("", GeneradorExcelFaltantes.humanizar(""));
        assertEquals("A b", GeneradorExcelFaltantes.humanizar("a_b"));
    }
}

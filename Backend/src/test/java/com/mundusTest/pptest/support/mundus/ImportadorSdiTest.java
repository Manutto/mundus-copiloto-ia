package com.mundusTest.pptest.support.mundus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.util.List;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

class ImportadorSdiTest {
    private final ImportadorSdi importador = new ImportadorSdi(new CatalogoSdi(JsonMapper.builder().build()));

    private static MockMultipartFile matriz(XSSFWorkbook libro) throws Exception {
        var bytes = new ByteArrayOutputStream();
        libro.write(bytes);
        return new MockMultipartFile("archivo", "matriz.xlsx", "application/octet-stream", bytes.toByteArray());
    }

    private static void fila(Sheet hoja, int numero, String etiqueta, String estado, String valor) {
        var fila = hoja.createRow(numero);
        fila.createCell(0).setCellValue(etiqueta);
        fila.createCell(2).setCellValue(estado);
        fila.createCell(3).setCellValue(valor);
    }

    @Test
    void importaLasCincoFilasYRespetaLasFasesYLasFechas() throws Exception {
        try (var libro = new XSSFWorkbook()) {
            var hoja = libro.createSheet("Descripción de Proyecto");
            fila(hoja, 0, "Encabezado sin mapeo", "", "");
            fila(hoja, 1, "Nombre del proyecto", "", "Línea");
            fila(hoja, 2, "Camino de acceso al proyecto", "", "");
            fila(hoja, 3, "Fechas e Hitos de Inicio y término", "disponible", "En enero");
            fila(hoja, 4, "2. Fase de Construcción", "", "");
            fila(hoja, 5, "Mano de obra requerida y jornada laboral", "disponible", "40 personas");
            fila(hoja, 6, "Requerimientos y cuantificación de insumos", "disponible", "Agua");
            fila(hoja, 7, "En general, indicar tipo, cantidad de residuos", "disponible", "Plástico");
            fila(hoja, 8, "2. Fase de Operación", "", "");
            fila(hoja, 9, "Tipo, Cantidad de residuos a generar", "pendiente", "Se descartará este valor");
            hoja.getRow(9).createCell(1).setCellValue("Confirmar con titular");
            hoja.getRow(9).createCell(4).setCellValue("Consultor");
            var fecha = hoja.getRow(9).createCell(5);
            fecha.setCellValue(LocalDate.of(2027, 1, 15));
            var estilo = libro.createCellStyle();
            estilo.setDataFormat(libro.createDataFormat().getFormat("yyyy-mm-dd"));
            fecha.setCellStyle(estilo);
            fila(hoja, 10, "3. Fase de Cierre", "", "");
            fila(hoja, 11, "Cronograma y duración de la fase de cierre", "no aplica", "");
            hoja.getRow(11).createCell(5).setCellValue("2027-03-01");

            var campos = importador.leer(matriz(libro));
            assertEquals(List.of("nombre_proyecto", "fechas_hitos", "mano_obra_construccion",
                    "insumos_construccion", "residuos_construccion", "residuos_operacion", "cronograma_cierre"),
                    campos.stream().map(c -> c.codigo()).toList());
            assertEquals("Línea", campos.get(0).valor());
            assertEquals("DISPONIBLE", campos.get(0).estado());
            assertNull(campos.get(5).valor());
            assertEquals("Confirmar con titular", campos.get(5).observacion());
            assertEquals("Consultor", campos.get(5).responsable());
            assertEquals(LocalDate.of(2027, 1, 15), campos.get(5).fechaEntrega());
            assertEquals(LocalDate.of(2027, 3, 1), campos.get(6).fechaEntrega());
            assertNull(campos.get(0).fechaEntrega());
        }
    }

    @Test
    void rechazaUnaHojaAusenteYUnaMatrizSinCampos() throws Exception {
        try (var libro = new XSSFWorkbook()) {
            libro.createSheet("Otra hoja");
            assertTrue(assertThrows(ResponseStatusException.class, () -> importador.leer(matriz(libro)))
                    .getReason().contains("Falta la hoja"));
            libro.createSheet("Descripción de Proyecto");
            assertTrue(assertThrows(ResponseStatusException.class, () -> importador.leer(matriz(libro)))
                    .getReason().contains("no contiene campos"));
        }
    }

    @Test
    void rechazaEstadoDuplicadoYFechaInvalida() throws Exception {
        try (var libro = new XSSFWorkbook()) {
            var hoja = libro.createSheet("Descripción de Proyecto");
            fila(hoja, 0, "Nombre del proyecto", "inicial", "Línea");
            assertTrue(assertThrows(ResponseStatusException.class, () -> importador.leer(matriz(libro)))
                    .getReason().contains("Estado desconocido"));
            hoja.getRow(0).getCell(2).setCellValue("disponible");
            fila(hoja, 1, "Nombre del proyecto", "pendiente", "");
            assertTrue(assertThrows(ResponseStatusException.class, () -> importador.leer(matriz(libro)))
                    .getReason().contains("más de una vez"));
            hoja.removeRow(hoja.getRow(1));
            hoja.getRow(0).createCell(5).setCellValue("fecha inválida");
            assertTrue(assertThrows(ResponseStatusException.class, () -> importador.leer(matriz(libro)))
                    .getReason().contains("AAAA-MM-DD"));
        }
    }
}

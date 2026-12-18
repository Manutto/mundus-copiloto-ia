package com.mundusTest.pptest.support.preinforme;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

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
        assertEquals("Observación", celda(h, 0, 3));
        assertEquals("Decisión que depende de este dato", celda(h, 0, 6));
        assertEquals("Origen", celda(h, 0, 7));
        assertEquals("Formulario", celda(h, 1, 7));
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
                                new FaltanteDTO("[PENDIENTE: Residuos]", "Falta", "Se resolverá con el dato", "Consultor")),
                        seccion("1.9.9", new FaltanteDTO("Otro", "m", " ", null))));
        Sheet h = hoja(xlsx);

        assertEquals(4, h.getLastRowNum());
        assertEquals("No informado", celda(h, 2, 3));
        assertEquals("Sugerencia por revisar", celda(h, 2, 7));
        assertEquals("Fijar los hitos de inicio y término de la fase y ordenar las actividades que dependen de ellos.", celda(h, 2, 6));
        assertEquals("Titular", celda(h, 2, 4));
        assertEquals("2026-12-15", celda(h, 2, 5));
        assertEquals("Falta", celda(h, 3, 3));
        assertEquals("Consultor", celda(h, 3, 4));
        assertEquals("Residuos", celda(h, 3, 1));
        assertEquals("Dimensionar el acopio y definir el retiro y el destino de los residuos.", celda(h, 3, 6));
        assertEquals("m", celda(h, 4, 3));
        assertEquals("", celda(h, 4, 4));
        assertEquals("", celda(h, 4, 5));
    }

    @Test
    void superficieTotalConservaLaFilaDelTitularYNoAgrupaSuperficiesPorObra() throws IOException {
        var generador = new GeneradorExcelFaltantes(Map.of("superficie_total", "Superficie total del proyecto"));
        byte[] xlsx = generador.generar(
                proyecto(campo("superficie_total", "1.5.3", "PENDIENTE", "Confirmar área", "Titular",
                        LocalDate.of(2027, 1, 15))),
                preinforme(seccion("1.5.3",
                        new FaltanteDTO("Superficie total", "Falta", "", "Consultor"),
                        new FaltanteDTO("Superficie total afectada por el proyecto.", "Falta", "", "Consultor"),
                        new FaltanteDTO("Superficie total de obras temporales", "Falta", "", "Consultor"))));
        Sheet h = hoja(xlsx);

        assertEquals(2, h.getLastRowNum());
        assertEquals("Superficie total del proyecto", celda(h, 1, 1));
        assertEquals("Confirmar área", celda(h, 1, 3));
        assertEquals("Titular", celda(h, 1, 4));
        assertEquals("2027-01-15", celda(h, 1, 5));
        assertEquals("Delimitar el área de intervención y distinguir la ocupación temporal de la permanente.", celda(h, 1, 6));
        assertEquals("Superficie total de obras temporales", celda(h, 2, 1));
    }

    @Test
    void identificaUnaSeccionFallidaComoTareaDeGeneracion() throws IOException {
        var fallida = new SeccionGeneradaDTO("1.2.2", "Representante legal", "SIN_INFORMACION", "",
                List.of(new FaltanteDTO("Representante legal", "Falló la generación", "Reintentar", "Equipo")),
                List.of(), new MetadatosDTO("error", false, 0, 0, 0, 0));

        Sheet h = hoja(new GeneradorExcelFaltantes().generar(proyecto(), preinforme(fallida)));

        assertEquals("Error de generación", celda(h, 1, 7));
        assertEquals("Reintentar la generación o completar la sección manualmente.", celda(h, 1, 6));
    }

    @Test
    void constructorSinCatalogoYHumanizar() throws IOException {
        byte[] xlsx = new GeneradorExcelFaltantes().generar(
                proyecto(campo("monto_total", "1.3.5", "PENDIENTE", null, null, null)), preinforme());

        assertEquals("Monto total", celda(hoja(xlsx), 1, 1));
        assertEquals("", GeneradorExcelFaltantes.humanizar(""));
        assertEquals("A b", GeneradorExcelFaltantes.humanizar("a_b"));
    }

    @ParameterizedTest
    @CsvSource({
        "1.5.2, Plano, Delimitar el emplazamiento",
        "1.2.2, Identificación, Confirmar la titularidad",
        "1.4.1, Antecedentes legales, Confirmar la titularidad",
        "1.10, Evacuación, Fijar cuándo",
        "1.10, Cierre inmediato, Fijar cuándo",
        "1.10, Monitoreo, Fijar qué eventos",
        "1.10, Evaluación, Fijar qué eventos",
        "1.10, Equipos, Dimensionar los recursos",
        "1.10, Vehículos, Dimensionar los recursos",
        "1.10, Capacitación, Determinar las medidas",
        "1.7.1, Plan de contingencias, Definir las medidas",
        "1.7.1, Plan de emergencia, Definir las medidas",
        "1.5.3, Área de ocupación, Delimitar el área",
        "1.7.1, Fecha de inicio, Fijar los hitos",
        "1.7.1, Hito, Fijar los hitos",
        "1.7.1, Mano de obra, Dimensionar los servicios",
        "1.7.1, Dotación, Dimensionar los servicios",
        "1.8.5, Poda, Fijar los trabajos",
        "1.8.5, Inspección, Fijar los intervalos",
        "1.3.4, Tipo, Confirmar la tipología",
        "1.3.6, Duración, Fijar el horizonte",
        "1.5.1, Ubicación, Precisar el emplazamiento",
        "1.5.4, Acceso, Definir qué accesos",
        "1.6.1, Obra, Definir la configuración",
        "1.7.5, Suministro, Dimensionar los suministros",
        "1.7.8, Retiro, Dimensionar el acopio",
        "1.7.9, Descarga, Dimensionar el tratamiento",
        "1.7.10, Insumo, Definir las condiciones de almacenamiento",
        "1.8.1, Proceso, Definir las condiciones de operación",
        "1.9.1, Retiro, Definir la secuencia"
    })
    void vinculaElDatoFaltanteConLaDecisionTecnica(String codigo, String dato, String inicioDecision) {
        var informe = preinforme(seccion(codigo, new FaltanteDTO(dato, "Por confirmar", "", null)));
        var filas = new GeneradorExcelFaltantes().filas(proyecto(), informe);
        assertEquals(1, filas.size());
        assertTrue(filas.get(0).decision().startsWith(inicioDecision), filas.get(0).decision());
    }
}

package com.mundusTest.pptest.service.preinforme;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mundusTest.pptest.dto.preinforme.SeccionGeneradaDTO;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AsistenteMockTests {

    private final AsistentePort asistente = new AsistenteMock();

    @Test
    void sinDatosDeclaraSinInformacionYGeneraFaltante() {
        SeccionGeneradaDTO s = asistente.redactar(new AsistentePort.Solicitud("1.3.6", "Vida útil", "DIA", "LAT de prueba", Map.of(), List.of()));
        assertEquals("SIN_INFORMACION", s.estado());
        assertEquals(1, s.faltantes().size());
        assertTrue(s.texto().contains("[PENDIENTE"));
    }

    @Test
    void conDatosDevuelveParcialSinFaltantes() {
        SeccionGeneradaDTO s =
                asistente.redactar(new AsistentePort.Solicitud("1.3.6", "Vida útil", "DIA", "LAT de prueba", Map.of("vida_util", "30"), List.of()));
        assertEquals("PARCIAL", s.estado());
        assertTrue(s.faltantes().isEmpty());
        assertEquals("mock", s.metadatos().modelo());
    }
    @Test
    void exponeLaVersionDelAgente() {
        assertEquals("mock-0.1.0", asistente.versionAgente());
    }
}
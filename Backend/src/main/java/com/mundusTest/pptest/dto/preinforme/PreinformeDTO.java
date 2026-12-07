package com.mundusTest.pptest.dto.preinforme;

import java.util.List;

public record PreinformeDTO(
        long id,
        long proyectoId,
        int proyectoVersion,
        int version,
        String estado,
        int seccionesTotal,
        int seccionesListas,
        List<SeccionGeneradaDTO> secciones) {
}

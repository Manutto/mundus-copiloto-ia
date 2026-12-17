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
        List<SeccionGeneradaDTO> secciones,
        String versionAgente,
        List<FilaSdiDTO> sdi) {

    public PreinformeDTO(long id, long proyectoId, int proyectoVersion, int version, String estado,
                         int seccionesTotal, int seccionesListas, List<SeccionGeneradaDTO> secciones,
                         String versionAgente) {
        this(id, proyectoId, proyectoVersion, version, estado, seccionesTotal, seccionesListas,
                secciones, versionAgente, List.of());
    }

    public PreinformeDTO(long id, long proyectoId, int proyectoVersion, int version, String estado,
                         int seccionesTotal, int seccionesListas, List<SeccionGeneradaDTO> secciones) {
        this(id, proyectoId, proyectoVersion, version, estado, seccionesTotal, seccionesListas,
                secciones, null);
    }
}

package com.mundusTest.pptest.service.preinforme;

import com.mundusTest.pptest.dto.mundus.CampoSdiDTO;
import com.mundusTest.pptest.dto.preinforme.SeccionGeneradaDTO;

import java.util.List;
import java.util.Map;

public interface AsistentePort {
    record Solicitud(
            String codigo,
            String titulo,
            String tipoIngreso,
            String proyecto,
            Map<String, Object> datosSdi,
            List<CampoSdiDTO> camposPendientes) {
    }
    SeccionGeneradaDTO redactar(Solicitud solicitud);
    default String versionAgente() { return "desconocida"; }
}

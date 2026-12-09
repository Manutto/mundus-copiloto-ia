package com.mundusTest.pptest.service.preinforme;

import com.mundusTest.pptest.dto.preinforme.SeccionGeneradaDTO;

import java.util.Map;

public interface AsistentePort {

    SeccionGeneradaDTO redactar(String codigo, String titulo, String consulta, Map<String, Object> datosProyecto);
    default String versionAgente() { return "desconocida"; }
}

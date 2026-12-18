package com.mundusTest.pptest.service.preinforme;

import com.mundusTest.pptest.dto.preinforme.SeccionGeneradaDTO;

import java.util.Map;
import java.util.List;

public interface AsistentePort {

    SeccionGeneradaDTO redactar(String codigo, String titulo, String consulta, Map<String, Object> datosProyecto);

    default SeccionGeneradaDTO redactar(String codigo, String titulo, String consulta, Map<String, Object> datos,
                                      String tipoIngreso, String proyecto, List<Pendiente> pendientes,
                                      ComparableDdp comparable) {
        return redactar(codigo, titulo, consulta, datos);
    }

    record Pendiente(String codigo, String etiqueta, String responsable) {}
    record ComparableDdp(String nombreProyecto, String tipologia, String descripcionTipologia) {}
    default String versionAgente() { return "desconocida"; }
}

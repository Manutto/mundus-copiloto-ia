package com.mundusTest.pptest.dto.preinforme;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public record SeccionGeneradaDTO(
        String codigo,
        String titulo,
        String estado,
        String texto,
        List<FaltanteDTO> faltantes,
        List<EvidenciaDTO> evidencias,
        MetadatosDTO metadatos) {
}

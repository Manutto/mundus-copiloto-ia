package com.mundusTest.pptest.dto.preinforme;

import java.util.List;

public record SeccionGeneradaDTO(
        String codigo,
        String titulo,
        String estado,
        String texto,
        List<FaltanteDTO> faltantes,
        List<EvidenciaDTO> evidencias,
        MetadatosDTO metadatos) {
}

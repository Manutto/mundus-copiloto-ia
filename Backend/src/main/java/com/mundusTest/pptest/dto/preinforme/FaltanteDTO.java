package com.mundusTest.pptest.dto.preinforme;

import java.util.List;

public record FaltanteDTO(
        String dato,
        String motivo,
        String decisionDependiente,
        String responsableSugerido,
        List<FuenteRevisionDTO> fuentes) {
    public FaltanteDTO {
        fuentes = fuentes == null ? List.of() : fuentes;
    }

    public FaltanteDTO(String dato, String motivo, String decisionDependiente, String responsableSugerido) {
        this(dato, motivo, decisionDependiente, responsableSugerido, List.of());
    }
}

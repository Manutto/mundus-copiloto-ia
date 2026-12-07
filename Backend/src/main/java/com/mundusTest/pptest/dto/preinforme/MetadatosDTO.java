package com.mundusTest.pptest.dto.preinforme;

public record MetadatosDTO(
        String modelo,
        boolean usoRespaldo,
        int tokensEntrada,
        int tokensSalida,
        long latenciaMs,
        int evidenciasDescartadas) {
}

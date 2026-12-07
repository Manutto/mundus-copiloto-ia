package com.mundusTest.pptest.dto.preinforme;

import java.math.BigDecimal;

public record MetricaModeloDTO(
        String modelo,
        long secciones,
        double latenciaPromedioMs,
        long tokensEntrada,
        long tokensSalida,
        BigDecimal costoUsd) {}
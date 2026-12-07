package com.mundusTest.pptest.dto.preinforme;

import java.math.BigDecimal;
import java.util.List;

public record MetricasDTO(
        long preinformesCompletos,
        BigDecimal costoPromedioPreinformeUsd,
        double latenciaPromedioSeccionMs,
        List<MetricaModeloDTO> porModelo,
        BigDecimal proyeccionMensualUsd,
        String supuestos) {}
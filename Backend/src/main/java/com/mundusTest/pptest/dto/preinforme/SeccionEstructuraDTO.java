package com.mundusTest.pptest.dto.preinforme;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;

/** Sección del catálogo C1 (estructura_ddp.json). */
@JsonIgnoreProperties(ignoreUnknown = true)
public record SeccionEstructuraDTO(
    String codigo,
    String codigoEia,
    String titulo,
    String tituloEia,
    List<String> aplicaA,
    List<String> camposSdi,
    String consultaBase,
    List<String> fuentes,
    boolean mvp) {
        public SeccionEstructuraDTO {
        aplicaA = aplicaA == null ? List.of() : aplicaA;
        camposSdi = camposSdi == null ? List.of() : camposSdi;
        fuentes = fuentes == null ? List.of() : fuentes;
    }
}
package com.mundusTest.pptest.dto.mundus;

import java.time.OffsetDateTime;

/** Fila del historial de versiones de un proyecto. */
public record VersionResumenDTO(
    int version, String motivoCambio, String creadoPor, OffsetDateTime creadoEn) {}

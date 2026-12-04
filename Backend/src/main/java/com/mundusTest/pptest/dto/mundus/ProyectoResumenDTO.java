package com.mundusTest.pptest.dto.mundus;

import java.time.OffsetDateTime;
import java.util.List;

/** Fila del listado de proyectos Mundus. */
public record ProyectoResumenDTO(
    long proyectoId,
    String nombre,
    String tipoIngreso,
    String tipologiaLiteral,
    List<String> regiones,
    int versionActual,
    OffsetDateTime creadoEn,
    OffsetDateTime actualizadoEn) {}

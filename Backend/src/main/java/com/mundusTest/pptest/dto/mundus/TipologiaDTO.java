package com.mundusTest.pptest.dto.mundus;

import jakarta.validation.constraints.NotBlank;

/** Tipología de ingreso según el art. 3 del Reglamento del SEIA (literal "b", "a.1", etc.). */
public record TipologiaDTO(@NotBlank String literal, String descripcion) {}

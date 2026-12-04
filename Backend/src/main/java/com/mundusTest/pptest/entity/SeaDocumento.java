package com.mundusTest.pptest.entity;

import java.util.Map;

/** Registro individual del índice SEA, preparado como JSON y sin usar ningún LLM. */
public record SeaDocumento(
    String tipoDocumento,
    int idDocumento,
    String nombre,
    String vigencia,
    Integer anioPublicacion,
    Map<String, Object> datos) {}

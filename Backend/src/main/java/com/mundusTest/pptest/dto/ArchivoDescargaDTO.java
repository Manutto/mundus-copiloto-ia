package com.mundusTest.pptest.dto;

/** Contenido de una descarga. El controller decide cómo representarlo en HTTP. */
public record ArchivoDescargaDTO(
    String nombre, String contentType, byte[] contenido, String sha256) {}

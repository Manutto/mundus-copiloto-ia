package com.mundusTest.pptest.dto;


import java.util.*;

public record PilotoRequest(
    double minLon,
    double minLat,
    double maxLon,
    double maxLat,
    String comuna,
    List<String> expedientes,
    int maxDocumentos,
    int maxPaginas,
    boolean snifa) {
  public void validar() {
    if (!Double.isFinite(minLon + minLat + maxLon + maxLat)
        || minLon < -180
        || maxLon > 180
        || minLat < -90
        || maxLat > 90
        || minLon >= maxLon
        || minLat >= maxLat
        || maxLon - minLon > 0.15
        || maxLat - minLat > 0.15)
      throw new IllegalArgumentException(
          "Área inválida o mayor al límite del piloto (0,15 grados).");
    if (expedientes == null
        || expedientes.isEmpty()
        || expedientes.size() > 10
        || expedientes.stream().anyMatch(x -> !x.matches("[0-9]{1,15}")))
      throw new IllegalArgumentException("Selecciona de 1 a 10 expedientes por ID.");
    if (maxDocumentos < 1 || maxDocumentos > 40 || maxPaginas < 1 || maxPaginas > 100)
      throw new IllegalArgumentException(
          "Límite: 1–40 documentos y 1–100 páginas por PDF y ejecución.");
    if (comuna == null || comuna.isBlank())
      throw new IllegalArgumentException("Indica la comuna para contrastar los puntos oficiales.");
  }
}

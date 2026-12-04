package com.mundusTest.pptest.dto;


import java.util.*;

public record RcaSeleccionRequest(List<String> expedientes) {
  public List<String> validar() {
    if (expedientes == null || expedientes.isEmpty() || expedientes.size() > 100)
      throw new IllegalArgumentException("Selecciona entre 1 y 100 EIA por lote");
    for (String id : expedientes)
      if (id == null || !id.matches("[1-9][0-9]{0,14}"))
        throw new IllegalArgumentException("Identificador EIA inválido");
    return new ArrayList<>(new LinkedHashSet<>(expedientes));
  }
}

package com.mundusTest.pptest.service.mundus;

import com.mundusTest.pptest.support.mundus.CatalogoSdi;
import com.mundusTest.pptest.support.mundus.RegionesChile;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/**
 * Entrega al formulario el catálogo SDI, la estructura de la DdP (C1) y las 16 regiones oficiales,
 * para que el frontend no duplique ninguna de esas listas.
 */
@Service
public class CatalogoSdiService {
  private final CatalogoSdi catalogo;

  public CatalogoSdiService(CatalogoSdi catalogo) {
    this.catalogo = catalogo;
  }

  public Map<String, Object> catalogoYEstructura() {
    Map<String, Object> respuesta = new LinkedHashMap<>();
    respuesta.put("catalogo", catalogo.catalogo());
    respuesta.put("estructura", catalogo.estructura());
    respuesta.put("regiones", regiones());
    return respuesta;
  }

  private static List<Map<String, String>> regiones() {
    return RegionesChile.REGIONES.stream()
        .map(r -> Map.of("nombre", r.nombre(), "codigoSeia", r.codigoSeia()))
        .toList();
  }
}

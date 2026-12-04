package com.mundusTest.pptest.controller;

import com.mundusTest.pptest.service.ProyectoSeiaFiltros;
import com.mundusTest.pptest.service.ProyectoSeiaService;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/proyectos")
public class ProyectoSeiaController {

  private final ProyectoSeiaService proyectoSeiaService;

  public ProyectoSeiaController(ProyectoSeiaService proyectoSeiaService) {
    this.proyectoSeiaService = proyectoSeiaService;
  }

  /**
   * Busca proyectos que tengan un punto geográfico registrado dentro del rectángulo. Las
   * coordenadas están en WGS84 (longitud/latitud, EPSG:4326).
   */
  @GetMapping("/area")
  public Map<String, Object> buscarEnArea(
      @RequestParam double minLon,
      @RequestParam double minLat,
      @RequestParam double maxLon,
      @RequestParam double maxLat,
      @RequestParam(defaultValue = "TODOS") String tipo,
      @RequestParam(defaultValue = "10") int limite) {

    ProyectoSeiaFiltros.validarArea(minLon, minLat, maxLon, maxLat, true);
    ProyectoSeiaFiltros.validarLimite(limite);
    return proyectoSeiaService.buscarEnArea(
        minLon, minLat, maxLon, maxLat, ProyectoSeiaFiltros.tipo(tipo), limite);
  }

  @GetMapping("/filtros")
  public Map<String, Object> filtros() {
    return ProyectoSeiaFiltros.catalogo();
  }

  @GetMapping("/buscar")
  public Map<String, Object> buscar(
      @RequestParam(required = false) String region,
      @RequestParam(required = false) Integer anio,
      @RequestParam(required = false) Double minLon,
      @RequestParam(required = false) Double minLat,
      @RequestParam(required = false) Double maxLon,
      @RequestParam(required = false) Double maxLat,
      @RequestParam(defaultValue = "TODOS") String tipo,
      @RequestParam(defaultValue = "50") int limite,
      @RequestParam(required = false) String nombre) {
    ProyectoSeiaFiltros.validarArea(minLon, minLat, maxLon, maxLat, false);
    ProyectoSeiaFiltros.validarLimite(limite);
    return proyectoSeiaService.buscar(
        minLon,
        minLat,
        maxLon,
        maxLat,
        ProyectoSeiaFiltros.tipo(tipo),
        limite,
        region,
        anio,
        nombre);
  }

  public Map<String, Object> buscar(
      String region,
      Integer anio,
      Double minLon,
      Double minLat,
      Double maxLon,
      Double maxLat,
      String tipo,
      int limite) {
    return buscar(region, anio, minLon, minLat, maxLon, maxLat, tipo, limite, null);
  }
}

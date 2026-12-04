package com.mundusTest.pptest.controller.guias;

import com.mundusTest.pptest.service.guias.SeaPdfLoteService;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

/** Operaciones internas de administración; proteger con autenticación antes de publicarlas. */
@RestController
@RequestMapping("/api/guias/pdf/lotes")
public class SeaPdfLoteController {
  private final SeaPdfLoteService servicio;

  public SeaPdfLoteController(SeaPdfLoteService servicio) {
    this.servicio = servicio;
  }

  @PostMapping
  public Map<String, Object> iniciar(@RequestParam(defaultValue = "PENDIENTES") String modo) {
    return servicio.iniciar(modo);
  }

  @GetMapping
  public List<Map<String, Object>> recientes(@RequestParam(defaultValue = "10") int limite) {
    if (limite < 1 || limite > 100)
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "limite debe estar entre 1 y 100");
    return servicio.recientes(limite);
  }

  @GetMapping("/{id}")
  public Map<String, Object> consultar(@PathVariable long id) {
    Map<String, Object> resultado = servicio.obtener(id);
    if (resultado == null)
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Lote no encontrado");
    return resultado;
  }

  @GetMapping("/{id}/detalles")
  public List<Map<String, Object>> detalles(
      @PathVariable long id,
      @RequestParam(required = false) String estado,
      @RequestParam(defaultValue = "100") int limite) {
    if (servicio.obtener(id) == null) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Lote no encontrado");
    }
    if (limite < 1 || limite > 500) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "limite debe estar entre 1 y 500");
    }
    return servicio.detalles(
        id,
        estado == null || estado.isBlank() ? null : estado.toUpperCase(java.util.Locale.ROOT),
        limite);
  }
}

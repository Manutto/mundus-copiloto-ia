package com.mundusTest.pptest.controller.guias;

import com.mundusTest.pptest.service.guias.SeaPdfConsultaService;
import com.mundusTest.pptest.service.guias.SeaPdfIngestaService;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/guias")
public class SeaPdfController {
  private static final Set<String> TIPOS = Set.of("GUIA", "CRITERIO");
  private final SeaPdfIngestaService servicio;
  private final SeaPdfConsultaService consulta;

  public SeaPdfController(SeaPdfIngestaService servicio, SeaPdfConsultaService consulta) {
    this.servicio = servicio;
    this.consulta = consulta;
  }

  @PostMapping("/{tipo}/{id}/procesar-pdf")
  public Map<String, Object> procesar(@PathVariable String tipo, @PathVariable int id) {
    return servicio.procesar(validarTipo(tipo), validarId(id));
  }

  @GetMapping("/{tipo}/{id}/pdf")
  public Map<String, Object> resumen(@PathVariable String tipo, @PathVariable int id) {
    Map<String, Object> version = consulta.versionActual(validarTipo(tipo), validarId(id));
    if (version == null)
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "PDF aún no procesado.");
    return version;
  }

  @GetMapping("/{tipo}/{id}/pdf/versiones")
  public List<Map<String, Object>> versiones(@PathVariable String tipo, @PathVariable int id) {
    return consulta.listarVersiones(validarTipo(tipo), validarId(id));
  }

  @GetMapping("/{tipo}/{id}/pdf/paginas")
  public List<Map<String, Object>> paginas(
      @PathVariable String tipo,
      @PathVariable int id,
      @RequestParam(defaultValue = "1") int desde,
      @RequestParam(defaultValue = "2") int limite) {
    String normalizado = validarTipo(tipo);
    validarId(id);
    if (desde < 1 || limite < 1 || limite > 10) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "desde >= 1 y límite entre 1 y 10.");
    }
    if (consulta.versionActual(normalizado, id) == null) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "PDF aún no procesado.");
    }
    return consulta.paginasActuales(normalizado, id, desde, limite);
  }

  @GetMapping("/{tipo}/{id}/pdf/original")
  public ResponseEntity<byte[]> descargarOriginal(@PathVariable String tipo, @PathVariable int id) {
    String normalizado = validarTipo(tipo);
    byte[] pdf = consulta.pdfActual(normalizado, validarId(id));
    if (pdf == null)
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "PDF aún no procesado.");
    return ResponseEntity.ok()
        .contentType(MediaType.APPLICATION_PDF)
        .header(
            HttpHeaders.CONTENT_DISPOSITION,
            "attachment; filename=\"sea-"
                + normalizado.toLowerCase(Locale.ROOT)
                + "-"
                + id
                + ".pdf\"")
        .body(pdf);
  }

  private String validarTipo(String tipo) {
    String valor = tipo.trim().toUpperCase(Locale.ROOT);
    if (!TIPOS.contains(valor)) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tipo válido: GUIA o CRITERIO.");
    }
    return valor;
  }

  private int validarId(int id) {
    if (id <= 0)
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El ID debe ser positivo.");
    return id;
  }
}

package com.mundusTest.pptest.controller.datos;

import com.mundusTest.pptest.dto.*;
import com.mundusTest.pptest.dto.RcaSeleccionRequest;
import com.mundusTest.pptest.service.datos.DatosTareas;
import com.mundusTest.pptest.service.datos.RcaService;
import com.mundusTest.pptest.support.datos.RcaPdf;
import java.util.*;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/datos/rca")
public class RcaController {
  private final RcaService rca;
  private final DatosTareas tareas;
  private final RcaPdf pdf;

  public RcaController(RcaService rca, DatosTareas tareas, RcaPdf pdf) {
    this.rca = rca;
    this.tareas = tareas;
    this.pdf = pdf;
  }

  @PostMapping("/lotes")
  public Object lote(@RequestBody RcaSeleccionRequest selection) {
    List<String> ids;
    try {
      ids = selection.validar();
    } catch (IllegalArgumentException e) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
    }
    return tareas.crear("EXTRAER_RCA_EIA", Map.of("expedientes", ids), task -> rca.lote(ids, task));
  }

  @GetMapping
  public Object listar() {
    return rca.listar();
  }

  @GetMapping("/extracciones/{id}")
  public Object obtener(@PathVariable long id) {
    return rca.obtener(id);
  }

  @GetMapping("/extracciones/{id}/exportar-json")
  public ResponseEntity<byte[]> exportar(@PathVariable long id) {
    return ResponseEntity.ok()
        .contentType(MediaType.APPLICATION_JSON)
        .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"rca-" + id + ".json\"")
        .body(rca.exportarJson(id));
  }

  @SuppressWarnings("unchecked")
  @GetMapping("/extracciones/{id}/exportar-pdf")
  public ResponseEntity<byte[]> exportarPdf(@PathVariable long id) throws java.io.IOException {
    var data = (Map<String, Object>) rca.obtener(id).get("datos");
    return ResponseEntity.ok()
        .contentType(MediaType.APPLICATION_PDF)
        .header(
            HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"rca-" + id + "-simple.pdf\"")
        .header("X-Content-Type-Options", "nosniff")
        .cacheControl(CacheControl.noStore())
        .body(pdf.generar(id, data));
  }
}

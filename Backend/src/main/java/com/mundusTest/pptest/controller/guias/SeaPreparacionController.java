package com.mundusTest.pptest.controller.guias;

import com.mundusTest.pptest.service.guias.SeaExportacionJsonService;
import com.mundusTest.pptest.service.guias.SeaPreparacionConsultaService;
import com.mundusTest.pptest.service.guias.SeaPreparacionLoteService;
import com.mundusTest.pptest.service.guias.SeaPreparacionService;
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
@RequestMapping("/api/guias/preparacion")
public class SeaPreparacionController {
  private static final Set<String> TIPOS = Set.of("GUIA", "CRITERIO");
  private final SeaPreparacionLoteService lotes;
  private final SeaPreparacionService servicio;
  private final SeaPreparacionConsultaService consulta;
  private final SeaExportacionJsonService exportacion;

  public SeaPreparacionController(
      SeaPreparacionLoteService lotes,
      SeaPreparacionService servicio,
      SeaPreparacionConsultaService consulta,
      SeaExportacionJsonService exportacion) {
    this.lotes = lotes;
    this.servicio = servicio;
    this.consulta = consulta;
    this.exportacion = exportacion;
  }

  @PostMapping("/lotes")
  public Map<String, Object> iniciar(@RequestParam(defaultValue = "false") boolean forzar) {
    return lotes.iniciar(forzar);
  }

  @GetMapping("/lotes/{id}")
  public Map<String, Object> estado(@PathVariable long id) {
    return lotes.estado(id);
  }

  @GetMapping("/auditoria")
  public Map<String, Object> auditoria() {
    return consulta.auditoria();
  }

  /**
   * Búsqueda léxica para verificar los datos, no reemplaza la recuperación vectorial de un futuro
   * RAG.
   */
  @GetMapping("/buscar")
  public List<Map<String, Object>> buscar(
      @RequestParam("q") String q, @RequestParam(defaultValue = "10") int limite) {
    if (q == null || q.isBlank() || q.length() > 250) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "q debe contener entre 1 y 250 caracteres");
    }
    return consulta.buscar(q.strip(), limite(limite, 30));
  }

  @GetMapping("/documentos")
  public List<Map<String, Object>> documentos(@RequestParam(defaultValue = "100") int limite) {
    return consulta.documentos(limite(limite, 500));
  }

  @GetMapping("/documentos/{tipo}/{id}")
  public Map<String, Object> detalle(@PathVariable String tipo, @PathVariable int id) {
    Map<String, Object> documento = consulta.detalle(tipo(tipo), id(id));
    if (documento == null)
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Documento inexistente.");
    return documento;
  }

  @GetMapping("/documentos/{tipo}/{id}/exportar-json")
  public ResponseEntity<Map<String, Object>> exportar(
      @PathVariable String tipo, @PathVariable int id) {
    String normalizado = tipo(tipo);
    return ResponseEntity.ok()
        .contentType(MediaType.APPLICATION_JSON)
        .header(
            HttpHeaders.CONTENT_DISPOSITION,
            "attachment; filename=\"sea-"
                + normalizado.toLowerCase(Locale.ROOT)
                + "-"
                + id
                + "-llm.json\"")
        .body(exportacion.exportar(normalizado, id(id)));
  }

  @GetMapping("/documentos/{tipo}/{id}/paginas")
  public List<Map<String, Object>> paginas(
      @PathVariable String tipo,
      @PathVariable int id,
      @RequestParam(defaultValue = "1") int desde,
      @RequestParam(defaultValue = "2") int limite) {
    if (desde < 1) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "desde >= 1");
    return consulta.paginas(tipo(tipo), id(id), desde, limite(limite, 10));
  }

  @GetMapping("/documentos/{tipo}/{id}/fragmentos")
  public List<Map<String, Object>> fragmentos(
      @PathVariable String tipo,
      @PathVariable int id,
      @RequestParam(defaultValue = "1") int desde,
      @RequestParam(defaultValue = "10") int limite) {
    if (desde < 1) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "desde >= 1");
    return consulta.fragmentos(tipo(tipo), id(id), desde, limite(limite, 100));
  }

  @PostMapping("/documentos/{tipo}/{id}/reprocesar")
  public Map<String, Object> reprocesar(@PathVariable String tipo, @PathVariable int id) {
    Map<String, Object> d = consulta.detalle(tipo(tipo), id(id));
    if (d == null || d.get("version_id") == null)
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No hay PDF para preparar.");
    return servicio.prepararVersion(((Number) d.get("version_id")).longValue(), true);
  }

  private String tipo(String tipo) {
    String t = tipo.toUpperCase(Locale.ROOT);
    if (!TIPOS.contains(t))
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tipo inválido");
    return t;
  }

  private int id(int id) {
    if (id < 1) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "ID inválido");
    return id;
  }

  private int limite(int limite, int max) {
    if (limite < 1 || limite > max)
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Límite inválido");
    return limite;
  }
}

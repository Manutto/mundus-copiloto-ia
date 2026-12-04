package com.mundusTest.pptest.controller.guias;

import com.mundusTest.pptest.service.guias.SeaGuiasService;
import com.mundusTest.pptest.service.guias.SeaSincronizacionService;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/guias")
public class SeaGuiasController {
  private static final Set<String> TIPOS = Set.of("GUIA", "CRITERIO");
  private final SeaSincronizacionService sincronizacion;
  private final SeaGuiasService catalogo;

  public SeaGuiasController(SeaSincronizacionService sincronizacion, SeaGuiasService catalogo) {
    this.sincronizacion = sincronizacion;
    this.catalogo = catalogo;
  }

  /** Llama al sitio del gobierno, descarga el último XLSX y lo guarda en PostgreSQL. */
  @PostMapping("/sincronizar")
  public Map<String, Object> sincronizar() {
    return sincronizacion.sincronizarDesdeSea();
  }

  /** Solo para pruebas/desarrollo: importar el mismo índice guardado en el computador. */
  @PostMapping(path = "/importar-excel", consumes = "multipart/form-data")
  public Map<String, Object> importar(@RequestParam("archivo") MultipartFile archivo)
      throws IOException {
    if (archivo.isEmpty())
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Selecciona un XLSX.");
    return sincronizacion.importarArchivo(archivo.getBytes());
  }

  @GetMapping("/resumen")
  public Map<String, Object> resumen() {
    return catalogo.resumen();
  }

  @GetMapping("/sincronizaciones")
  public List<Map<String, Object>> sincronizaciones(@RequestParam(defaultValue = "20") int limite) {
    if (limite < 1 || limite > 100)
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Límite entre 1 y 100.");
    return catalogo.historial(limite);
  }

  @GetMapping
  public List<Map<String, Object>> listar(
      @RequestParam(required = false) String tipo,
      @RequestParam(required = false) String vigencia,
      @RequestParam(defaultValue = "100") int limite) {
    if (limite < 1 || limite > 500)
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Límite entre 1 y 500.");
    return catalogo.listar(normalizarTipo(tipo), vacioANulo(vigencia), limite);
  }

  @GetMapping("/{tipo}/{id}")
  public Map<String, Object> obtener(@PathVariable String tipo, @PathVariable int id) {
    if (id < 1) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "ID debe ser positivo.");
    Map<String, Object> documento = catalogo.obtener(normalizarTipo(tipo), id);
    if (documento == null)
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Documento no encontrado.");
    return documento;
  }

  private String vacioANulo(String valor) {
    return valor == null || valor.isBlank() ? null : valor.trim();
  }

  private String normalizarTipo(String tipo) {
    if (tipo == null || tipo.isBlank()) return null;
    String normalizado = tipo.trim().toUpperCase(Locale.ROOT);
    if (!TIPOS.contains(normalizado)) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tipo válido: GUIA o CRITERIO.");
    }
    return normalizado;
  }
}

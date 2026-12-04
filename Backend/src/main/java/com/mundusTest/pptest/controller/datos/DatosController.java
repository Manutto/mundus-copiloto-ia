package com.mundusTest.pptest.controller.datos;

import com.mundusTest.pptest.dto.*;
import com.mundusTest.pptest.dto.ArchivoDescargaDTO;
import com.mundusTest.pptest.dto.PilotoRequest;
import com.mundusTest.pptest.service.datos.DatosService;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

/** Adaptador HTTP: delega consultas y operaciones al servicio de aplicación. */
@RestController
@RequestMapping("/api/datos")
public class DatosController {
  private final DatosService service;

  public DatosController(DatosService service) {
    this.service = service;
  }

  @GetMapping("/resumen")
  public Object resumen() {
    return service.resumen();
  }

  @GetMapping("/fuentes")
  public Object fuentes() {
    return service.fuentes();
  }

  @GetMapping("/proyectos")
  public Object proyectos() {
    return service.proyectos();
  }

  @GetMapping("/proyectos/{id}")
  public Object proyecto(@PathVariable String id) {
    return service.proyecto(id);
  }

  @GetMapping("/preparaciones")
  public Object preparaciones() {
    return service.preparaciones();
  }

  @GetMapping("/preparaciones/{id}")
  public Object preparacion(@PathVariable long id) {
    return service.preparacion(id);
  }

  @GetMapping("/tareas")
  public Object tareas() {
    return service.tareas();
  }

  @GetMapping("/tareas/{id}")
  public Object tarea(@PathVariable long id) {
    return service.tarea(id);
  }

  @PostMapping("/matrices/preparar")
  public Object matrices() {
    return service.matrices();
  }

  @GetMapping("/guias-pas")
  public Object guiasPas() {
    return service.guiasPas();
  }

  @GetMapping("/guias-pas/{id}")
  public Object guiaPas(@PathVariable long id) {
    return service.guiaPas(id);
  }

  @GetMapping("/proyectos/{id}/matriz-permisos")
  public Object matriz(@PathVariable String id) {
    return service.matriz(id);
  }

  @GetMapping("/proyectos/{id}/corpus")
  public Object corpus(@PathVariable String id) {
    return service.corpus(id);
  }

  @GetMapping("/proyectos/{id}/matriz-permisos/exportar-json")
  public ResponseEntity<byte[]> matrizJson(@PathVariable String id) {
    return descarga(service.matrizJson(id));
  }

  @PostMapping("/formatos/revisar")
  public Object formatos() {
    return service.formatos();
  }

  @PostMapping("/proyectos/{project}/descargar")
  public Object descargar(
      @PathVariable String project,
      @RequestParam(defaultValue = "40") int documentos,
      @RequestParam(defaultValue = "SEIA") String fuente) {
    return service.descargar(project, documentos, fuente);
  }

  @PostMapping("/documentos/{documento}/preparar-completo")
  public Object completo(@PathVariable long documento) {
    return service.completo(documento);
  }

  @PostMapping("/pilotos")
  public Object piloto(@RequestBody PilotoRequest p) {
    return service.piloto(p);
  }

  @PostMapping("/proyectos/{project}/continuar")
  public Object continuar(
      @PathVariable String project,
      @RequestParam(defaultValue = "8") int documentos,
      @RequestParam(defaultValue = "25") int paginas,
      @RequestParam(defaultValue = "TODAS") String fuente) {
    return service.continuar(project, documentos, paginas, fuente);
  }

  @PostMapping("/preparaciones/guias/{tipo}/{documento}")
  public Object guia(
      @PathVariable String tipo,
      @PathVariable int documento,
      @RequestParam(defaultValue = "1") int desde,
      @RequestParam(defaultValue = "25") int hasta,
      @RequestParam(defaultValue = "true") boolean ocr) {
    return service.guia(tipo, documento, desde, hasta, ocr);
  }

  @PostMapping("/documentos/{documento}/preparar")
  public Object documento(
      @PathVariable long documento,
      @RequestParam(defaultValue = "1") int desde,
      @RequestParam(defaultValue = "25") int hasta,
      @RequestParam(defaultValue = "true") boolean ocr) {
    return service.documento(documento, desde, hasta, ocr);
  }

  @GetMapping("/proyectos/{id}/exportar-json")
  public ResponseEntity<byte[]> exportar(@PathVariable String id) {
    return descarga(service.exportar(id));
  }

  @GetMapping("/preparaciones/{id}/exportar-json")
  public ResponseEntity<byte[]> exportarPreparacion(@PathVariable long id) {
    return descarga(service.exportarPreparacion(id));
  }

  @GetMapping("/documentos/{id}/original")
  public ResponseEntity<byte[]> original(
      @PathVariable long id, @RequestParam(required = false) Long version) {
    return descarga(service.original(id, version));
  }

  private ResponseEntity<byte[]> descarga(ArchivoDescargaDTO archivo) {
    var response =
        ResponseEntity.ok()
            .contentType(MediaType.parseMediaType(archivo.contentType()))
            .header(
                HttpHeaders.CONTENT_DISPOSITION,
                "attachment; filename=\"" + archivo.nombre() + "\"")
            .header("X-Content-Type-Options", "nosniff");
    if (archivo.sha256() != null) response.header("X-SHA256", archivo.sha256());
    return response.body(archivo.contenido());
  }
}

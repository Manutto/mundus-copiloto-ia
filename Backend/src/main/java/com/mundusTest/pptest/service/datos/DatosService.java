package com.mundusTest.pptest.service.datos;

import com.mundusTest.pptest.dto.*;
import com.mundusTest.pptest.dto.ArchivoDescargaDTO;
import com.mundusTest.pptest.dto.DocumentoDescargadoDTO;
import com.mundusTest.pptest.dto.PilotoRequest;
import com.mundusTest.pptest.repository.datos.DatosRepositorio;
import com.mundusTest.pptest.support.datos.DatosIntegridad;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@org.springframework.stereotype.Service
public class DatosService {
  private final DatosRepositorio repo;
  private final DatosTareas tareas;
  private final DatosPreparacionService preparacion;
  private final DatosIngestaService ingesta;
  private final DatosExportacion exportacion;
  private final DatosMatrizService matrices;
  private final DatosCorpusService corpus;

  public DatosService(
      DatosRepositorio repo,
      DatosTareas tareas,
      DatosPreparacionService preparacion,
      DatosIngestaService ingesta,
      DatosExportacion exportacion,
      DatosMatrizService matrices,
      DatosCorpusService corpus) {
    this.repo = repo;
    this.tareas = tareas;
    this.preparacion = preparacion;
    this.ingesta = ingesta;
    this.exportacion = exportacion;
    this.matrices = matrices;
    this.corpus = corpus;
  }

  public Object resumen() {
    return repo.resumen();
  }

  public Object fuentes() {
    return repo.fuentesEnEspera();
  }

  public Object proyectos() {
    return repo.proyectos();
  }

  public Object proyecto(String id) {
    return Map.of("documentos", repo.documentos(id), "evidencias_pas", repo.permisos(id));
  }

  public Object preparaciones() {
    return repo.preparaciones();
  }

  public Object preparacion(long id) {
    var data = repo.preparacion(id);
    DatosIntegridad.verificar(data);
    return data;
  }

  public Object tareas() {
    return tareas.listar();
  }

  public Object tarea(long id) {
    return tareas.obtener(id);
  }

  public Object matrices() {
    return tareas.crear(
        "PREPARAR_MATRICES_PAS",
        Map.of("algoritmo", DatosMatrizService.ALGORITMO),
        id -> matrices.preparar());
  }

  public Object guiasPas() {
    return matrices.guias();
  }

  public Object guiaPas(long id) {
    return matrices.guia(id);
  }

  public Object matriz(String id) {
    return matrices.obtener(id);
  }

  public Object corpus(String id) {
    return corpus.exportar(id);
  }

  public ArchivoDescargaDTO matrizJson(String id) {
    return json("matriz-permisos-" + id + ".json", matrices.obtener(id));
  }

  public Object formatos() {
    return tareas.crear("REVISAR_FORMATOS", Map.of(), ingesta::revisarFormatos);
  }

  public Object descargar(String project, int documentos, String fuente) {
    if (documentos < 1 || documentos > 40 || !List.of("TODAS", "SEIA", "SNIFA").contains(fuente))
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Límites o fuente inválidos");
    if (!Boolean.TRUE.equals(repo.existeProyecto(project)))
      throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    return tareas.crear(
        "DESCARGAR_ORIGINALES",
        Map.of("expediente", project, "documentos", documentos, "fuente", fuente),
        id -> ingesta.consumir(project, documentos, 0, id, fuente));
  }

  public Object completo(long documento) {
    return tareas.crear(
        "PREPARAR_PDF_COMPLETO",
        Map.of("documento", documento),
        id -> preparacion.completo(documento, id, tareas));
  }

  public Object piloto(PilotoRequest p) {
    try {
      p.validar();
    } catch (IllegalArgumentException e) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
    }
    return tareas.crear("PILOTO_EXPEDIENTES", Map.of("piloto", p), id -> ingesta.piloto(p, id));
  }

  public Object continuar(String project, int documentos, int paginas, String fuente) {
    if (documentos < 1 || documentos > 40 || paginas < 1 || paginas > 100)
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Límites inválidos");
    if (!List.of("TODAS", "SNIFA", "SEIA").contains(fuente))
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Fuente inválida");
    if (!Boolean.TRUE.equals(repo.existeProyecto(project)))
      throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    return tareas.crear(
        "CONTINUAR_EXPEDIENTE",
        Map.of(
            "expediente", project, "documentos", documentos, "paginas", paginas, "fuente", fuente),
        id -> ingesta.consumir(project, documentos, paginas, id, fuente));
  }

  public Object guia(String tipo, int documento, int desde, int hasta, boolean ocr) {
    if (!List.of("GUIA", "CRITERIO").contains(tipo))
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tipo inválido");
    rango(desde, hasta);
    return tareas.crear(
        "PREPARAR_CATALOGO",
        Map.of("tipo", tipo, "documento", documento, "desde", desde, "hasta", hasta, "ocr", ocr),
        id -> preparacion.guia(tipo, documento, desde, hasta, ocr));
  }

  public Object documento(long documento, int desde, int hasta, boolean ocr) {
    rango(desde, hasta);
    return tareas.crear(
        "PREPARAR_PDF_EXPEDIENTE",
        Map.of("documento", documento, "desde", desde, "hasta", hasta, "ocr", ocr),
        id -> preparacion.documento(documento, desde, hasta, ocr));
  }

  private void rango(int desde, int hasta) {
    if (desde < 1 || hasta < desde || hasta > 600 || hasta - desde >= 100)
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "Rango de 1–100 páginas, máximo página 600");
  }

  public ArchivoDescargaDTO exportar(String id) {
    return json("expediente-" + id + ".json", exportacion.proyecto(id));
  }

  public ArchivoDescargaDTO exportarPreparacion(long id) {
    var data = new LinkedHashMap<>(repo.preparacion(id));
    DatosIntegridad.verificar(data);
    data.put("procedencia", repo.procedenciaPreparacion(id).get(0));
    return json("preparacion-" + id + ".json", data);
  }

  private ArchivoDescargaDTO json(String name, Object data) {
    byte[] bytes = repo.json(data).getBytes(StandardCharsets.UTF_8);
    return new ArchivoDescargaDTO(name, "application/json", bytes, null);
  }

  public ArchivoDescargaDTO original(long id, Long version) {
    var rows = version == null ? repo.ultimaVersionOriginal(id) : repo.versionOriginal(id, version);
    if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    var row = rows.get(0);
    byte[] bytes = (byte[]) row.get("contenido");
    String ext = new DocumentoDescargadoDTO("", "", bytes).pdf() ? "pdf" : "bin";
    return new ArchivoDescargaDTO(
        "documento-" + id + "-version-" + row.get("id") + "." + ext,
        "application/octet-stream",
        bytes,
        String.valueOf(row.get("sha256")));
  }
}

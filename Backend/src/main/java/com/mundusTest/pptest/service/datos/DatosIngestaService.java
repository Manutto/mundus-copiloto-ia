package com.mundusTest.pptest.service.datos;

import com.mundusTest.pptest.dto.*;
import com.mundusTest.pptest.dto.DocumentoDescargadoDTO;
import com.mundusTest.pptest.dto.PilotoRequest;
import com.mundusTest.pptest.repository.datos.DatosRepositorio;
import com.mundusTest.pptest.service.ProyectoSeiaService;
import com.mundusTest.pptest.support.datos.ExpedienteParser;
import java.time.Instant;
import java.util.*;
import org.springframework.stereotype.Service;

@Service
public class DatosIngestaService {
  private final DatosRepositorio repo;
  private final DatosHttp http;
  private final ExpedienteParser parser;
  private final DatosPreparacionService preparacion;
  private final ProyectoSeiaService seia;
  private final DatosTareas tareas;

  public DatosIngestaService(
      DatosRepositorio repo,
      DatosHttp http,
      ExpedienteParser parser,
      DatosPreparacionService preparacion,
      ProyectoSeiaService seia,
      DatosTareas tareas) {
    this.repo = repo;
    this.http = http;
    this.parser = parser;
    this.preparacion = preparacion;
    this.seia = seia;
    this.tareas = tareas;
  }

  @SuppressWarnings("unchecked")
  public Map<String, Object> piloto(PilotoRequest p, long tarea) throws Exception {
    p.validar();
    tareas.avance(tarea, "Consultando proyectos oficiales y paginando el área");
    Map<String, Object> snapshot =
        seia.buscarCompleta(p.minLon(), p.minLat(), p.maxLon(), p.maxLat());
    List<Map<String, Object>> all = (List<Map<String, Object>>) snapshot.get("proyectos");
    Map<String, Map<String, Object>> selected = new LinkedHashMap<>();
    for (var project : all) {
      var attrs = (Map<String, Object>) project.get("attributes");
      Object raw = attrs.get("ID_EXPEDIENTE");
      if (!(raw instanceof Number n)) continue;
      String id = String.valueOf(n.longValue());
      if (p.expedientes().contains(id)
          && ExpedienteParser.normalizar(String.valueOf(attrs.get("COMUNAS")))
              .contains(ExpedienteParser.normalizar(p.comuna()))) selected.put(id, project);
    }
    if (selected.size() != new HashSet<>(p.expedientes()).size())
      throw new IllegalArgumentException(
          "Algún expediente no aparece dentro del área y comuna elegidas. No se incorporaron"
              + " coincidencias por nombre.");
    List<Map<String, Object>> outcomes = new ArrayList<>();
    for (var entry : selected.entrySet()) {
      String id = repo.proyecto(entry.getValue());
      tareas.avance(
          tarea,
          "Indexando expediente "
              + id
              + " ("
              + (outcomes.size() + 1)
              + "/"
              + selected.size()
              + ")");
      List<String> errors = new ArrayList<>();
      for (String url :
          List.of(
              "https://seia.sea.gob.cl/expediente/xhr_documentos.php?id_expediente=" + id,
              "https://seia.sea.gob.cl/expediente/ficha/fichaPrincipal.php?modo=ficha&id_expediente="
                  + id)) {
        long doc =
            repo.documento(
                id,
                new ExpedienteParser.Enlace(
                    url,
                    url.contains("xhr_")
                        ? "Índice público de documentos"
                        : "Ficha principal del expediente",
                    "INDICE",
                    0,
                    Map.of(
                        "fuente",
                        "SEIA",
                        "alcance",
                        "Índice observado, no garantía de expediente íntegro")));
        try {
          incorporar(id, doc, url, 0, Map.of());
        } catch (Exception e) {
          fallo(doc, e);
          errors.add(url + ": " + DatosTareas.mensaje(e));
        }
      }
      if (p.snifa() && id.equals("2132014586")) {
        // Unidad física homónima: su relación con esta evaluación NO está validada.
        Map<String, Object> relation =
            Map.of(
                "fuente",
                "SNIFA",
                "unidad_fiscalizable_id",
                12075,
                "relacion_expediente",
                "NO_VERIFICADA",
                "advertencia",
                "Coincidencia de establecimiento; no atribuir sus instrumentos a este expediente"
                    + " sin revisión.");
        String url = "https://snifa.sma.gob.cl/UnidadFiscalizable/Ficha/12075";
        long doc =
            repo.documento(
                id,
                new ExpedienteParser.Enlace(
                    url,
                    "SNIFA: Clínica Santa María (relación por verificar)",
                    "UNIDAD_FISCALIZABLE",
                    85,
                    relation));
        try {
          incorporar(id, doc, url, 0, relation);
        } catch (Exception e) {
          fallo(doc, e);
          errors.add(DatosTareas.mensaje(e));
        }
      }
      var consumed = consumir(id, p.maxDocumentos(), p.maxPaginas(), tarea);
      errors.addAll((List<String>) consumed.get("errores"));
      outcomes.add(
          Map.of(
              "expediente_id",
              id,
              "descargas_intentadas",
              consumed.get("intentados"),
              "errores",
              errors,
              "cobertura_completa",
              false,
              "motivo",
              "PilotoRequest con presupuesto explícito; revisar pendientes, formatos y páginas no"
                  + " procesadas."));
    }
    Map<String, Object> result = new LinkedHashMap<>();
    result.put("schema_version", "mundus-piloto-v1");
    result.put("consultado_en", Instant.now().toString());
    result.put("consulta_geografica", snapshot);
    result.put("seleccion", p);
    result.put("proyectos", outcomes);
    result.put("con_alertas", true);
    result.put("llm_conectada", false);
    return result;
  }

  public Map<String, Object> consumir(String project, int budget, int pages, long task) {
    return consumir(project, budget, pages, task, "TODAS");
  }

  public Map<String, Object> consumir(
      String project, int budget, int pages, long task, String fuente) {
    if (budget < 1 || budget > 40 || pages < 0 || pages > 100)
      throw new IllegalArgumentException("Límites de descarga inválidos");
    List<String> errors = new ArrayList<>();
    Set<Long> attempted = new LinkedHashSet<>();
    int count = 0;
    while (count < budget) {
      var pending =
          repo.pendientes(project, 200, fuente).stream()
              .filter(d -> !attempted.contains(((Number) d.get("id")).longValue()))
              .findFirst();
      if (pending.isEmpty()) break;
      var d = pending.get();
      long id = ((Number) d.get("id")).longValue();
      attempted.add(id);
      count++;
      tareas.avance(
          task,
          "Expediente "
              + project
              + ": documento "
              + count
              + "/"
              + budget
              + " · "
              + d.get("titulo"));
      try {
        var metadata = repo.metadatosDocumento(id).get(0).get("metadatos");
        @SuppressWarnings("unchecked")
        Map<String, Object> meta = (Map<String, Object>) metadata;
        incorporar(project, id, String.valueOf(d.get("url")), pages, meta);
      } catch (DatosHttp.FuenteLimitada e) {
        fallo(id, e);
        errors.add(DatosTareas.mensaje(e));
        return Map.of(
            "expediente_id",
            project,
            "intentados",
            count,
            "documentos_intentados",
            new ArrayList<>(attempted),
            "errores",
            errors,
            "con_alertas",
            true,
            "espera_fuente",
            Map.of("host", e.host, "reintentar_desde", e.hasta.toString()));
      } catch (Exception e) {
        fallo(id, e);
        errors.add("Documento " + id + ": " + DatosTareas.mensaje(e));
      }
    }
    return Map.of(
        "expediente_id",
        project,
        "intentados",
        count,
        "documentos_intentados",
        new ArrayList<>(attempted),
        "errores",
        errors,
        "con_alertas",
        true);
  }

  private void incorporar(
      String project, long doc, String url, int pages, Map<String, Object> inherited)
      throws Exception {
    DocumentoDescargadoDTO response = http.descargar(url);
    if (response.pdf()) {
      long version = repo.version(doc, response, null, null);
      if (pages > 0)
        try {
          preparacion.preparar("EXPEDIENTE", version, response.bytes(), 1, pages, true);
        } catch (Exception e) {
          repo.mensajeDocumento(
              "PDF conservado; preparación pendiente: " + DatosTareas.mensaje(e), doc);
          throw e;
        }
    } else if (response.esHtml()) {
      var html = response.html();
      Map<String, Object> structure = parser.estructuraHtml(html);
      String text = (String) structure.get("texto");
      if (text.isBlank() || html.title().toLowerCase(Locale.ROOT).contains("access denied"))
        throw new IllegalStateException("La fuente devolvió una página vacía o de acceso denegado");
      long version = repo.version(doc, response, text, structure);
      preparacion.mencionesHtml(version, text);
      for (var link : parser.enlaces(html)) {
        Map<String, Object> meta = new LinkedHashMap<>(link.metadatos());
        for (String key :
            List.of("fuente", "unidad_fiscalizable_id", "relacion_expediente", "advertencia"))
          if (inherited.containsKey(key)) meta.put(key, inherited.get(key));
        repo.documento(
            project,
            new ExpedienteParser.Enlace(
                link.url(), link.titulo(), link.tipo(), link.prioridad(), meta));
      }
    } else {
      repo.version(doc, response, null, null);
      repo.marcarFormatoPendiente(doc);
    }
  }

  private void fallo(long doc, Exception e) {
    if (e instanceof DatosHttp.FuenteLimitada) {
      repo.marcarEsperaDocumento(DatosTareas.mensaje(e), doc);
      return;
    }
    repo.registrarErrorDocumento(DatosTareas.mensaje(e), doc);
  }

  /** Reprocesa originales ya descargados: no vuelve a consultar el portal. */
  public Map<String, Object> revisarFormatos(long task) throws Exception {
    repo.excluirNavegacion();
    int processed = 0;
    List<String> errors = new ArrayList<>();
    var rows = repo.originalesRevisables();
    for (var row : rows) {
      long doc = ((Number) row.get("documento_id")).longValue();
      DocumentoDescargadoDTO response =
          new DocumentoDescargadoDTO(
              (String) row.get("url_final"),
              (String) row.get("content_type"),
              (byte[]) row.get("contenido"));
      if (!response.esHtml()) continue;
      tareas.avance(task, "Recuperando HTML con tipo genérico: documento " + doc);
      try {
        var html = response.html();
        var structure = parser.estructuraHtml(html);
        String text = (String) structure.get("texto");
        long version = repo.version(doc, response, text, structure);
        preparacion.mencionesHtml(version, text);
        @SuppressWarnings("unchecked")
        Map<String, Object> inherited =
            (Map<String, Object>) repo.metadatosDocumento(doc).get(0).get("metadatos");
        for (var link : parser.enlaces(html)) {
          Map<String, Object> meta = new LinkedHashMap<>(link.metadatos());
          for (String key :
              List.of("fuente", "unidad_fiscalizable_id", "relacion_expediente", "advertencia"))
            if (inherited.containsKey(key)) meta.put(key, inherited.get(key));
          repo.documento(
              (String) row.get("expediente_id"),
              new ExpedienteParser.Enlace(
                  link.url(), link.titulo(), link.tipo(), link.prioridad(), meta));
        }
        processed++;
      } catch (Exception e) {
        errors.add("Documento " + doc + ": " + DatosTareas.mensaje(e));
      }
    }
    repo.excluirNavegacion();
    return Map.of("html_recuperados", processed, "errores", errors, "con_alertas", true);
  }
}

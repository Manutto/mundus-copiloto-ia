package com.mundusTest.pptest.service.datos;

import com.mundusTest.pptest.repository.datos.DatosRepositorio;
import com.mundusTest.pptest.support.datos.DatosFragmentos;
import com.mundusTest.pptest.support.datos.DatosIntegridad;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

/** Exportación de texto y procedencia sin imágenes ni coordenadas de cada palabra. */
@Service
public class DatosCorpusService {
  private final DatosRepositorio repo;
  private final JsonMapper mapper;

  public DatosCorpusService(DatosRepositorio repo, JsonMapper mapper) {
    this.repo = repo;
    this.mapper = mapper;
  }

  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  @SuppressWarnings("unchecked")
  public Map<String, Object> exportar(String project) {
    var projects = repo.fichaCorpus(project);
    if (projects.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    var versions = repo.versionesCorpus(project);
    Map<String, Map<String, Object>> source = new LinkedHashMap<>();
    versions.forEach(v -> source.put(v.get("version_id").toString(), v));
    List<Map<String, Object>> chunks = new ArrayList<>();
    Map<String, Cobertura> coverage = new LinkedHashMap<>();
    for (var v : versions)
      if (Boolean.TRUE.equals(v.get("es_pdf")))
        coverage.put(v.get("version_id").toString(), new Cobertura());
    repo.textosHtmlCorpus(project)
        .forEach(
            versionHtml -> {
              String id = versionHtml.get("id").toString();
              for (var chunk :
                  DatosFragmentos.html(
                      versionHtml.get("id"), ((String) versionHtml.get("texto")))) {
                DatosIntegridad.verificarCita(
                    ((String) versionHtml.get("texto")),
                    ((Number) chunk.get("offset_inicio")).intValue(),
                    ((Number) chunk.get("offset_fin")).intValue(),
                    (String) chunk.get("texto"),
                    (String) chunk.get("sha256_texto"));
                Map<String, Object> row = new LinkedHashMap<>(chunk);
                row.put("origen", "HTML");
                row.put("fuente", source.get(id));
                row.put("alertas", List.of("HTML_SIN_VALIDACION_TECNICA"));
                row.put("offset_sobre", "datos_documento_version.texto");
                chunks.add(row);
              }
            });
    Set<String> chosenPages = new HashSet<>();
    repo.preparacionesCorpus(project)
        .forEach(
            preparacion -> {
              String version = ((String) preparacion.get("origen_id"));
              Map<String, Object> result =
                  mapper.readValue(((String) preparacion.get("resultado")), Map.class);
              var src = source.get(version);
              if (src == null || !Objects.equals(src.get("sha256"), result.get("sha256_pdf")))
                throw new IllegalStateException("PDF y preparación no coinciden");
              DatosIntegridad.verificar(result);
              Set<Integer> selected = new HashSet<>();
              Cobertura c = coverage.computeIfAbsent(version, x -> new Cobertura());
              c.total = ((Number) result.get("total_paginas_pdf")).intValue();
              for (var page : (List<Map<String, Object>>) result.get("paginas")) {
                int n = ((Number) page.get("pagina_pdf")).intValue();
                c.pages.set(n);
                if (chosenPages.add(version + ":" + n)) selected.add(n);
              }
              for (var chunk : (List<Map<String, Object>>) result.get("fragmentos"))
                if (selected.contains(((Number) chunk.get("pagina_pdf")).intValue())) {
                  Map<String, Object> row = new LinkedHashMap<>(chunk);
                  row.put("preparacion_id", preparacion.get("id"));
                  row.put("version_id", version);
                  row.put("fuente", src);
                  row.put("offset_sobre", "datos_preparacion.paginas.bloques.texto");
                  row.put("algoritmo", result.get("algoritmo"));
                  row.put("validacion_humana", false);
                  chunks.add(row);
                }
            });
    List<Map<String, Object>> states = new ArrayList<>();
    for (var item : coverage.entrySet()) {
      var c = item.getValue();
      Map<String, Object> state = new LinkedHashMap<>();
      state.put("version_id", item.getKey());
      state.put("documento_id", source.get(item.getKey()).get("documento_id"));
      state.put("total_paginas_pdf", c.total);
      state.put("paginas_extraidas", c.pages.cardinality());
      state.put("cobertura_paginas_completa", c.total > 0 && c.total == c.pages.cardinality());
      state.put("validacion_humana", false);
      if (c.total == 0) state.put("estado", "SIN_PREPARAR");
      states.add(state);
    }
    return Map.of(
        "schema_version",
        "mundus-corpus-proyecto-v1",
        "proyecto",
        projects.get(0),
        "documentos",
        repo.documentos(project),
        "versiones",
        versions,
        "fragmentos",
        chunks,
        "cobertura_pdf",
        states,
        "validado_para_llm",
        false,
        "llm_conectada",
        false);
  }

  private static class Cobertura {
    int total;
    BitSet pages = new BitSet();
  }
}

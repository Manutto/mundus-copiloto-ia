package com.mundusTest.pptest.service.datos;

import com.mundusTest.pptest.repository.datos.DatosRepositorio;
import com.mundusTest.pptest.service.guias.SeaTextoPreparador;
import com.mundusTest.pptest.support.datos.DatosIntegridad;
import com.mundusTest.pptest.support.datos.ExpedienteParser;
import com.mundusTest.pptest.support.datos.GuiaPasSecciones;
import java.util.*;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

/** Relaciones documentales verificables; la interpretación de aplicabilidad permanece pendiente. */
@Service
public class DatosMatrizService {
  public static final String ALGORITMO = "matriz-proyecto-pas-guia-v1";
  private final DatosRepositorio repo;
  private final JsonMapper mapper;

  public DatosMatrizService(DatosRepositorio repo, JsonMapper mapper) {
    this.repo = repo;
    this.mapper = mapper;
  }

  @Transactional
  public Map<String, Object> preparar() {
    int guides = 0, sections = 0;
    List<String> alerts = new ArrayList<>();
    var catalog = repo.catalogoGuiasPreparadas();
    for (var g : catalog) {
      String article = GuiaPasSecciones.articulo((String) g.get("nombre"));
      if (article == null) continue;
      long version = ((Number) g.get("version_id")).longValue();
      List<GuiaPasSecciones.Pagina> pages = repo.paginasGuia(version);
      String full = String.join("\n", pages.stream().map(GuiaPasSecciones.Pagina::texto).toList());
      String law =
          Pattern.compile(
                      "(?is)(?:decreto\\s+supremo|D\\.?\\s*S\\.?).{0,40}?\\b40\\b.{0,100}?\\b2012\\b")
                  .matcher(full)
                  .find()
              ? "DS 40/2012"
              : "NO_IDENTIFICADO";
      var extracted = GuiaPasSecciones.extraer(pages);
      sections += extracted.size();
      Map<String, Object> data = new LinkedHashMap<>(g);
      data.put("articulo", article);
      data.put("reglamento_referencia", law);
      data.put("secciones", extracted);
      data.put("offset_sobre", "sea_pagina_preparada.texto_limpio");
      data.put("offset_unidad", "UTF-16, fin exclusivo");
      data.put("validacion_tecnica", false);
      data.put(
          "advertencia_temporal",
          "Edición del catálogo consultado; no acredita qué guía se utilizó al evaluar un proyecto"
              + " histórico ni sustituye la normativa aplicable a su fecha.");
      data.put(
          "cobertura_extraccion",
          Map.of(
              "paginas_preparadas",
              pages.size(),
              "total_paginas_pdf",
              g.get("total_paginas_pdf"),
              "paginas_sin_texto",
              pages.stream().filter(p -> p.texto().isBlank()).count(),
              "estructura_visual_validada",
              false));
      data.put(
          "alertas",
          extracted.isEmpty()
              ? List.of("SECCIONES_NO_LOCALIZADAS")
              : List.of("LECTURA_Y_ALCANCE_REQUIEREN_REVISION"));
      verificarGuia(data, pages);
      String content = repo.json(data), sha = hash(data);
      repo.guardarGuiaPas(version, ALGORITMO, sha, content);
      guides++;
      if (extracted.stream()
          .noneMatch(s -> s.get("categoria").equals("CONTENIDOS_TECNICOS_FORMALES")))
        alerts.add("GUIA/" + g.get("id_documento") + ": contenidos técnicos no localizados");
    }
    List<Map<String, Object>> outcomes = new ArrayList<>();
    for (var p : repo.proyectos()) {
      String id = (String) p.get("expediente_id");
      Map<String, Object> matrix = construir(id);
      String json = repo.json(matrix);
      repo.guardarMatriz(id, ALGORITMO, hash(matrix), json);
      outcomes.add(Map.of("expediente_id", id, "filas", ((List<?>) matrix.get("permisos")).size()));
    }
    return Map.of(
        "guias_pas",
        guides,
        "secciones_literales",
        sections,
        "proyectos",
        outcomes,
        "alertas",
        alerts,
        "con_alertas",
        true,
        "llm_conectada",
        false);
  }

  @SuppressWarnings("unchecked")
  private void verificarGuia(Map<String, Object> data, List<GuiaPasSecciones.Pagina> pages) {
    Map<Integer, String> texts = new HashMap<>();
    pages.forEach(p -> texts.put(p.numero(), p.texto()));
    for (var s : (List<Map<String, Object>>) data.get("secciones"))
      for (var f : (List<Map<String, Object>>) s.get("fragmentos"))
        DatosIntegridad.verificarCita(
            texts.get(((Number) f.get("pagina_pdf")).intValue()),
            ((Number) f.get("offset_inicio")).intValue(),
            ((Number) f.get("offset_fin")).intValue(),
            (String) f.get("texto"),
            (String) f.get("sha256_texto"));
  }

  public List<Map<String, Object>> guias() {
    return repo.guiasPas(ALGORITMO);
  }

  public Map<String, Object> guia(long id) {
    var rows = repo.guiaPas(id);
    if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    @SuppressWarnings("unchecked")
    var data = (Map<String, Object>) rows.get(0).get("datos");
    if (!hash(data).equals(rows.get(0).get("sha256_resultado")))
      throw new IllegalStateException("Índice de guía alterado");
    var pages = repo.paginasGuiaSinAlertas(((Number) data.get("version_id")).longValue());
    verificarGuia(data, pages);
    return data;
  }

  public Map<String, Object> obtener(String project) {
    var rows = repo.ultimaMatriz(project, ALGORITMO);
    if (rows.isEmpty())
      throw new ResponseStatusException(
          HttpStatus.NOT_FOUND, "Prepara la matriz documental primero");
    @SuppressWarnings("unchecked")
    var result = new LinkedHashMap<>((Map<String, Object>) rows.get(0).get("datos"));
    if (!hash(result).equals(rows.get(0).get("sha256_resultado")))
      throw new IllegalStateException("Matriz documental alterada");
    verificarMatriz(result);
    result.put(
        "actualizacion_pendiente", !Objects.equals(result.get("huella_fuentes"), huella(project)));
    result.put("matriz_id", rows.get(0).get("id"));
    result.put("preparado_en", rows.get(0).get("creado_en"));
    return result;
  }

  @SuppressWarnings("unchecked")
  private Map<String, Object> construir(String project) {
    var attrs = repo.fichaMatriz(project).get(0);
    List<Map<String, Object>> evidence = repo.permisos(project);
    Map<String, List<Map<String, Object>>> groups = new TreeMap<>();
    for (var e : evidence)
      groups
          .computeIfAbsent(e.get("reglamento") + ":" + e.get("articulo"), x -> new ArrayList<>())
          .add(e);
    List<Map<String, Object>> available = guias();
    List<Map<String, Object>> rows = new ArrayList<>();
    for (var group : groups.values()) {
      String article = (String) group.get(0).get("articulo"),
          law = (String) group.get(0).get("reglamento");
      List<Map<String, Object>> refs = new ArrayList<>();
      for (var g : available)
        if (article.equals(g.get("articulo")) && !law.startsWith("DS 95")) {
          Map<String, Object> guide = guia(((Number) g.get("id")).longValue());
          String compatibility =
              law.equals(guide.get("reglamento_referencia")) && !law.equals("NO_IDENTIFICADO")
                  ? "COINCIDE_REGLAMENTO_EXPLICITO"
                  : "CANDIDATA_VERIFICAR_REGLAMENTO";
          refs.add(
              Map.of(
                  "guia_pas_id",
                  g.get("id"),
                  "tipo_relacion",
                  "REFERENCIA_TECNICA_POR_ARTICULO",
                  "compatibilidad_normativa",
                  compatibility,
                  "guia",
                  guide));
        }
      List<Map<String, Object>> citations = new ArrayList<>();
      boolean excluded = false;
      for (var e : group) {
        verificarEvidencia(e);
        var meta = repo.metadatosVersion(e.get("version_id")).get(0).get("metadatos");
        boolean snifa =
            "NO_VERIFICADA".equals(((Map<String, Object>) meta).get("relacion_expediente"));
        excluded |= snifa;
        Map<String, Object> cite = new LinkedHashMap<>(e);
        cite.put("lectura_candidata", clasificar((String) e.get("cita")));
        cite.put("relacion_establecimiento", snifa ? "NO_VERIFICADA" : "INDICE_EXPEDIENTE");
        citations.add(cite);
      }
      Map<String, Object> row = new LinkedHashMap<>();
      row.put("articulo", article);
      row.put("reglamento_en_citas", law);
      row.put("estado_permiso", "NO_DETERMINADO");
      row.put("evidencias", citations);
      row.put("guias_referencia", refs);
      row.put("guia_disponible", !refs.isEmpty());
      row.put("validacion_tecnica", false);
      row.put("aplicabilidad_a_proyecto_nuevo", "NO_EVALUADA");
      row.put("relacion_snifa_sin_confirmar", excluded);
      row.put(
          "pendientes",
          refs.isEmpty()
              ? List.of(
                  "Vincular fuente normativa o guía correspondiente",
                  "Verificar estado y aplicabilidad del permiso")
              : List.of(
                  "Verificar estado y aplicabilidad del permiso",
                  "Revisar alcance de cada requisito y edición aplicable"));
      rows.add(row);
    }
    return Map.of(
        "schema_version",
        "mundus-matriz-permisos-v1",
        "algoritmo",
        ALGORITMO,
        "proyecto",
        attrs,
        "permisos",
        rows,
        "huella_fuentes",
        huella(project),
        "cobertura",
        repo.coberturaDocumentos(project),
        "calidad",
        Map.of(
            "validado_para_llm",
            false,
            "expediente_completo",
            false,
            "validacion_tecnica",
            false,
            "alcance",
            "Relaciones candidatas sobre el contenido procesado; no demuestra exhaustividad ni"
                + " otorgamiento sectorial. Las guías son referencias del catálogo y pueden ser"
                + " posteriores al expediente."),
        "llm_conectada",
        false);
  }

  @SuppressWarnings("unchecked")
  private void verificarEvidencia(Map<String, Object> e) {
    String key = (String) e.get("bloque_id"), text = null;
    if (key.equals("html.texto")) text = repo.textoVersion(e.get("version_id"));
    else {
      String[] parts = key.split(":", 3);
      if (parts.length != 3) throw new IllegalStateException("Referencia PDF inválida");
      var prep = repo.origenPreparacion(Long.parseLong(parts[1])).get(0);
      if (!"EXPEDIENTE".equals(prep.get("origen_tipo"))
          || !String.valueOf(e.get("version_id")).equals(prep.get("origen_id")))
        throw new IllegalStateException("La evidencia corresponde a otra versión");
      text = DatosIntegridad.verificar((Map<String, Object>) prep.get("resultado")).get(parts[2]);
    }
    DatosIntegridad.verificarCita(
        text,
        ((Number) e.get("offset_inicio")).intValue(),
        ((Number) e.get("offset_fin")).intValue(),
        (String) e.get("cita"),
        (String) e.get("sha256_cita"));
  }

  public static String clasificar(String quote) {
    String text = ExpedienteParser.normalizar(quote);
    if (text.matches("(?s).*\\b(no aplica|no corresponde|no requiere|no es aplicable)\\b.*"))
      return "INDICIO_NO_APLICABILIDAD_REVISAR_SUJETO";
    if (text.contains("pronuncio conforme") || text.contains("pronunciamiento favorable"))
      return "INDICIO_PRONUNCIAMIENTO_FAVORABLE_NO_ACREDITA_OTORGAMIENTO_SECTORIAL";
    if (text.contains("se solicita") || text.contains("debera presentar"))
      return "INDICIO_SOLICITUD_ANTECEDENTES_REVISAR_SUJETO";
    if (text.contains("se presenta") || text.contains("se adjunta"))
      return "INDICIO_PRESENTACION_ANTECEDENTES_REVISAR_SUJETO";
    return "MENCION_SIN_ESTADO_VERIFICADO";
  }

  @SuppressWarnings("unchecked")
  private void verificarMatriz(Map<String, Object> data) {
    for (var row : (List<Map<String, Object>>) data.get("permisos")) {
      for (var e : (List<Map<String, Object>>) row.get("evidencias")) verificarEvidencia(e);
      for (var g : (List<Map<String, Object>>) row.get("guias_referencia"))
        guia(((Number) g.get("guia_pas_id")).longValue());
    }
  }

  private String huella(String id) {
    return hash(
        Map.of(
            "evidencias",
            repo.permisos(id),
            "documentos",
            repo.estadoVersionesProyecto(id),
            "guias",
            guias(),
            "proyecto",
            repo.atributosProyecto(id)));
  }

  private String hash(Object data) {
    return SeaTextoPreparador.sha256(
        repo.json(canonico(mapper.readValue(repo.json(data), Object.class))));
  }

  private Object canonico(Object data) {
    if (data instanceof Map<?, ?> map) {
      Map<String, Object> sorted = new TreeMap<>();
      map.forEach((k, v) -> sorted.put(k.toString(), canonico(v)));
      return sorted;
    }
    if (data instanceof List<?> list) return list.stream().map(this::canonico).toList();
    return data;
  }
}

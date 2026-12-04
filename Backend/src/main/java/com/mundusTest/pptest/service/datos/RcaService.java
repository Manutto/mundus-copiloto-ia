package com.mundusTest.pptest.service.datos;

import com.mundusTest.pptest.repository.datos.DatosRepositorio;
import com.mundusTest.pptest.service.ProyectoSeiaFiltros;
import com.mundusTest.pptest.service.ProyectoSeiaService;
import com.mundusTest.pptest.support.datos.ExpedienteParser;
import com.mundusTest.pptest.support.datos.PermisoExtractor;
import com.mundusTest.pptest.support.datos.RcaExtractor;
import java.util.*;
import org.springframework.stereotype.Service;

@Service
public class RcaService {
  private final DatosRepositorio repo;
  private final DatosHttp http;
  private final ExpedienteParser parser;
  private final DatosPreparacionService preparacion;
  private final DatosTareas tareas;
  private final ProyectoSeiaService seia;
  private final RcaExtractor extractor;

  public RcaService(
      DatosRepositorio repo,
      DatosHttp http,
      ExpedienteParser parser,
      DatosPreparacionService preparacion,
      DatosTareas tareas,
      ProyectoSeiaService seia,
      RcaExtractor extractor) {
    this.repo = repo;
    this.http = http;
    this.parser = parser;
    this.preparacion = preparacion;
    this.tareas = tareas;
    this.seia = seia;
    this.extractor = extractor;
  }

  public static boolean esRca(ExpedienteParser.Enlace link) {
    String title = ExpedienteParser.normalizar(link.titulo()).replaceAll("\\s+", " ");
    return (title.startsWith("resolucion") && title.contains("calificacion ambiental")
            || title.matches("rca(?:\\s.*)?"))
        && !title.contains("notificacion")
        && !title.contains("observaciones")
        && !title.contains("rectifica")
        && !title.contains("modifica");
  }

  @SuppressWarnings("unchecked")
  public Map<String, Object> lote(List<String> ids, long task) {
    List<Map<String, Object>> results = new ArrayList<>();
    int position = 0;
    for (String id : ids) {
      Map<String, Object> item = new LinkedHashMap<>();
      item.put("expediente_id", id);
      try {
        tareas.avance(
            task, "EIA " + (++position) + "/" + ids.size() + ": verificando expediente " + id);
        var project = seia.obtenerEia(id);
        repo.proyecto(project);
        var attrs = (Map<String, Object>) project.get("attributes");
        item.put("nombre", attrs.get("NOMBRE_PROYECTO"));
        String indexUrl =
            "https://seia.sea.gob.cl/expediente/xhr_documentos.php?id_expediente=" + id;
        var index = http.descargar(indexUrl);
        if (!index.esHtml())
          throw new IllegalStateException("El SEA no devolvió el índice HTML del expediente");
        long indexDoc =
            repo.documento(
                id,
                new ExpedienteParser.Enlace(
                    indexUrl, "Índice oficial de evaluación EIA", "INDICE", 10, Map.of()));
        var html = index.html();
        repo.version(indexDoc, index, html.text(), parser.estructuraHtml(html));
        var candidates = parser.enlaces(html).stream().filter(RcaService::esRca).toList();
        List<Map<String, Object>> resolutions = new ArrayList<>();
        item.put("resoluciones", resolutions);
        if (candidates.isEmpty()) item.put("estado", "SIN_RCA_LOCALIZADA");
        for (var link : candidates) {
          var resolution = new LinkedHashMap<String, Object>();
          resolution.put("url_indice", indexUrl);
          resolution.put("url", link.url());
          try {
            tareas.avance(
                task,
                "EIA "
                    + position
                    + "/"
                    + ids.size()
                    + ": descargando RCA de "
                    + attrs.get("NOMBRE_PROYECTO"));
            long document = pdf(id, link, 0, new HashSet<>());
            preparacion.completo(document, task, tareas);
            var version = repo.ultimaVersionDocumento(document);
            long versionId = ((Number) version.get("id")).longValue();
            var pageRows =
                repo.paginasRca(String.valueOf(versionId), DatosPreparacionService.ALGORITMO);
            var pages =
                pageRows.stream()
                    .map(
                        r -> {
                          var p = new LinkedHashMap<>((Map<String, Object>) r.get("pagina"));
                          p.put("preparacion_id", r.get("preparacion_id"));
                          return (Map<String, Object>) p;
                        })
                    .toList();
            Map<Integer, Object> sourcePreparations = new HashMap<>();
            pages.forEach(
                p ->
                    sourcePreparations.put(
                        ((Number) p.get("pagina_pdf")).intValue(), p.get("preparacion_id")));
            Integer total =
                repo.totalPaginasPreparadas(
                    String.valueOf(versionId), DatosPreparacionService.ALGORITMO);
            Map<String, Object> data = extractor.extraer(pages, Objects.requireNonNull(total));
            if (!reconoceContenidoRca(pages))
              throw new IllegalStateException(
                  "El PDF no pudo verificarse automáticamente como RCA; revisar original y OCR");
            String region = String.valueOf(attrs.getOrDefault("REGION", "NO_INFORMADA"));
            String regionName =
                ProyectoSeiaFiltros.REGIONES.stream()
                    .filter(r -> r.codigo().equals(region))
                    .map(ProyectoSeiaFiltros.Region::nombre)
                    .findFirst()
                    .orElse(region);
            data.put("expediente_id", id);
            data.put("nombre_proyecto", attrs.get("NOMBRE_PROYECTO"));
            data.put(
                "region",
                Map.of(
                    "codigo",
                    region,
                    "nombre",
                    regionName,
                    "origen",
                    "Ficha oficial de proyectos SEA; texto RCA disponible por página",
                    "fuente_url",
                    "https://arcgisv11.sea.gob.cl/server/rest/services/WEBServices/ProyectosSEIA/MapServer/1/query?where=ID_EXPEDIENTE%3D"
                        + id
                        + "&outFields=*&f=json"));
            data.put(
                "original",
                Map.of(
                    "documento_id",
                    document,
                    "version_id",
                    versionId,
                    "sha256",
                    version.get("sha256"),
                    "url",
                    version.get("url_final"),
                    "indice_url",
                    indexUrl,
                    "fila_indice",
                    link.metadatos().getOrDefault("fila_indice", List.of())));
            RcaExtractor.verificar(data);
            String json = repo.json(ordenar(data)),
                hash =
                    DatosRepositorio.hash(json.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            Long extraction =
                repo.guardarExtraccionRca(id, versionId, RcaExtractor.ALGORITMO, hash, json);
            for (var mention : (List<Map<String, Object>>) data.get("menciones_pas")) {
              int page = ((Number) mention.get("pagina_pdf")).intValue();
              repo.evidencia(
                  versionId,
                  page,
                  "prep:" + sourcePreparations.get(page) + ":" + mention.get("bloque_id"),
                  new PermisoExtractor.Mencion(
                      (String) mention.get("articulo"),
                      (String) mention.get("reglamento"),
                      (String) mention.get("texto"),
                      ((Number) mention.get("offset_inicio")).intValue(),
                      ((Number) mention.get("offset_fin")).intValue()),
                  "MENCION_RCA_EN_" + mention.get("metodo"));
            }
            resolution.put("estado", "EXTRAIDA_REQUIERE_REVISION");
            resolution.put("extraccion_id", extraction);
            resolution.put("documento_id", document);
            resolution.put("version_id", versionId);
            resolution.put("cobertura", data.get("cobertura"));
            resolution.put("campos_sin_delimitar", data.get("campos_sin_delimitar"));
          } catch (Exception e) {
            resolution.put("estado", "ERROR");
            resolution.put("mensaje", DatosTareas.mensaje(e));
          }
          resolutions.add(resolution);
        }
        if (!candidates.isEmpty())
          item.put(
              "estado",
              resolutions.stream().anyMatch(r -> "ERROR".equals(r.get("estado")))
                  ? "CON_ERRORES"
                  : "EXTRAIDA_REQUIERE_REVISION");
      } catch (Exception e) {
        item.put("estado", "ERROR");
        item.put("mensaje", DatosTareas.mensaje(e));
      }
      results.add(item);
      repo.resultadoParcialTarea(
          repo.json(
              Map.of(
                  "proyectos",
                  results,
                  "seleccionados",
                  ids.size(),
                  "procesados",
                  results.size(),
                  "con_alertas",
                  true)),
          task);
    }
    return Map.of(
        "proyectos",
        results,
        "seleccionados",
        ids.size(),
        "procesados",
        results.size(),
        "con_alertas",
        true,
        "contiene_llm",
        false);
  }

  private long pdf(String project, ExpedienteParser.Enlace link, int depth, Set<String> visited)
      throws Exception {
    if (depth > 4 || !visited.add(link.url()))
      throw new IllegalStateException("Enlace RCA circular o demasiadas redirecciones HTML");
    long doc = repo.documento(project, link);
    var download = http.descargar(link.url());
    if (download.pdf()) {
      repo.version(doc, download, null, null);
      return doc;
    }
    if (!download.esHtml())
      throw new IllegalStateException("El enlace RCA no entregó PDF ni una página con PDF");
    var html = download.html();
    repo.version(doc, download, html.text(), parser.estructuraHtml(html));
    var children = parser.enlaces(html);
    if (children.isEmpty())
      throw new IllegalStateException(
          "La página RCA no ofrece un PDF descargable; revisar fuente oficial");
    // Seguir sólo archivos documentales del visor, nunca expedientes o enlaces de navegación.
    Exception last = null;
    int attempts = 0;
    for (var child : children) {
      if (++attempts > 12) break;
      try {
        return pdf(
            project,
            new ExpedienteParser.Enlace(
                child.url(),
                link.titulo(),
                "RCA",
                90,
                Map.of("indice_url", link.url(), "origen_rca", link.url())),
            depth + 1,
            visited);
      } catch (Exception e) {
        last = e;
      }
    }
    throw new IllegalStateException(
        "No se pudo obtener el PDF RCA: "
            + (last == null ? "sin enlace" : DatosTareas.mensaje(last)));
  }

  /**
   * El índice oficial ya identificó la RCA. Algunas resoluciones antiguas sólo la nombran al
   * resolver.
   */
  public static boolean reconoceContenidoRca(List<Map<String, Object>> pages) {
    String first =
        ExpedienteParser.normalizar(
                pages.stream()
                    .limit(2)
                    .map(p -> String.valueOf(p.get("texto_lectura")))
                    .reduce("", (a, b) -> a + " " + b))
            .replaceAll("\\s+", " ");
    if (first.contains("califica ambientalmente") || first.contains("calificacion ambiental"))
      return true;
    String full =
        ExpedienteParser.normalizar(
                pages.stream()
                    .map(p -> String.valueOf(p.get("texto_lectura")))
                    .reduce("", (a, b) -> a + " " + b))
            .replaceAll("\\s+", " ");
    return first.contains("resolucion exenta")
        && full.contains("resuelve")
        && full.matches(
            ".*\\bcalificar\\s+(?:ambientalmente\\s+)?(?:des)?favorable(?:mente)?\\b.*");
  }

  public List<Map<String, Object>> listar() {
    return repo.listarExtraccionesRca();
  }

  @SuppressWarnings("unchecked")
  public Map<String, Object> obtener(long id) {
    var rows = repo.extraccionRca(id);
    if (rows.isEmpty())
      throw new org.springframework.web.server.ResponseStatusException(
          org.springframework.http.HttpStatus.NOT_FOUND);
    var row = rows.get(0);
    var data = (Map<String, Object>) row.get("datos");
    RcaExtractor.verificar(data);
    if (Set.of(
                "rca-considerandos-literales-v2",
                "rca-considerandos-literales-v3",
                "rca-considerandos-literales-v4",
                "rca-considerandos-literales-v5",
                "rca-considerandos-literales-v6")
            .contains(data.get("algoritmo"))
        && !row.get("sha256_resultado")
            .equals(
                DatosRepositorio.hash(
                    repo.json(ordenar(data)).getBytes(java.nio.charset.StandardCharsets.UTF_8))))
      throw new IllegalStateException("El JSON RCA no coincide con su huella guardada");
    var source = (Map<String, Object>) data.get("original");
    String sha = repo.huellaVersionDocumento(source.get("version_id"), source.get("documento_id"));
    if (!source.get("sha256").equals(sha))
      throw new IllegalStateException("La RCA no coincide con su versión original");
    return row;
  }

  public byte[] exportarJson(long id) {
    return repo.json(obtener(id)).getBytes(java.nio.charset.StandardCharsets.UTF_8);
  }

  private static Object ordenar(Object value) {
    if (value instanceof Map<?, ?> map) {
      var sorted = new TreeMap<String, Object>();
      map.forEach((k, v) -> sorted.put(String.valueOf(k), ordenar(v)));
      return sorted;
    }
    if (value instanceof List<?> list) return list.stream().map(RcaService::ordenar).toList();
    return value;
  }
}

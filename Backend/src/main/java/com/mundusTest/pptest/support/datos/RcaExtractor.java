package com.mundusTest.pptest.support.datos;

import com.mundusTest.pptest.repository.datos.DatosRepositorio;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/** Segmentación literal por considerandos: no resume ni determina permisos otorgados. */
@Component
public class RcaExtractor {
  public static final String ALGORITMO = "rca-considerandos-literales-v6";
  private static final Pattern CONSIDERANDO =
      Pattern.compile("(?imu)^\\h*(?:\\d{1,2}\\h*[°º.,;:\\-]*|[Il|OZzSs][°º.,;:]?)\\h*Que\\b");
  private static final Pattern SIN_NUMERO = Pattern.compile("(?m)(?:\\A|\\n\\h*\\n)(\\h*Que\\b)");
  private static final Pattern RESUELVE =
      Pattern.compile("(?imu)^\\h*(?:RESUELVO|RESUELVE|SE\\h+RESUELVE)\\h*:?\\h*$");
  private static final Pattern ARTICULO =
      Pattern.compile(
          "(?iu)\\bart[ií]culo[\\s|]*(?:N[°ºo.]?[\\s|]*)?(\\d{2,3})(?!\\d)[\\s|]*[°º]?[\\s|]*del?[\\s|]+(?:RSEIA\\b|Reglamento\\s+(?:del?\\s+)?(?:SEIA\\b|Sistema\\s+de\\s+Evaluaci[oó]n\\s+de\\s+Impacto\\s+Ambiental\\b))");

  private record Bloque(
      int pagina, String id, String texto, String metodo, Object alertas, int inicio, int fin) {}

  private record Titulo(int inicio, int fin, String campo, String titulo) {}

  @SuppressWarnings("unchecked")
  public Map<String, Object> extraer(List<Map<String, Object>> pages, int total) {
    StringBuilder text = new StringBuilder();
    List<Bloque> blocks = new ArrayList<>();
    Set<Integer> numbers = new HashSet<>();
    List<Map<String, Object>> compact = new ArrayList<>();
    List<Map<String, Object>> unreadable = new ArrayList<>();
    int ocr = 0;
    for (var page : pages) {
      int number = ((Number) page.get("pagina_pdf")).intValue();
      if (number < 1 || number > total || !numbers.add(number))
        throw new IllegalArgumentException("Página RCA repetida o fuera de rango");
      String method = String.valueOf(page.get("metodo"));
      if (method.equals("OCR")) ocr++;
      List<Map<String, Object>> clean = new ArrayList<>();
      for (var b : (List<Map<String, Object>>) page.get("bloques")) {
        String value = (String) b.get("texto");
        int start = text.length();
        text.append(value).append("\n\n");
        blocks.add(
            new Bloque(
                number,
                String.valueOf(b.get("id")),
                value,
                method,
                page.get("alertas"),
                start,
                start + value.length()));
        clean.add(
            Map.of(
                "id",
                b.get("id"),
                "texto",
                value,
                "sha256_texto",
                sha(value),
                "tipo",
                b.get("tipo")));
      }
      var copy = new LinkedHashMap<String, Object>();
      for (String k :
          List.of(
              "pagina_pdf",
              "metodo",
              "confianza_ocr",
              "alertas",
              "texto_nativo_original",
              "sha256_texto_nativo")) copy.put(k, page.get(k));
      if (page.containsKey("preparacion_id"))
        copy.put("preparacion_id", page.get("preparacion_id"));
      for (String k : List.of("ocr_texto_original_motor", "ocr_orden_reconstruido"))
        if (page.containsKey(k)) copy.put(k, page.get(k));
      copy.put("bloques", clean);
      compact.add(copy);
      String read = String.valueOf(page.getOrDefault("texto_lectura", ""));
      String alerts = String.valueOf(page.get("alertas"));
      if (read.isBlank()
          || alerts.contains("OCR_NO_")
          || alerts.contains("OCR_SIN_RESULTADO")
          || alerts.contains("OCR_BAJA_CONFIANZA"))
        unreadable.add(
            Map.of("pagina_pdf", number, "alertas", page.getOrDefault("alertas", List.of())));
    }
    if (numbers.size() != total)
      throw new IllegalArgumentException(
          "Faltan páginas de la RCA: " + numbers.size() + " de " + total);
    String full = text.toString();
    var matcher = CONSIDERANDO.matcher(full);
    List<int[]> starts = new ArrayList<>();
    while (matcher.find()) starts.add(new int[] {matcher.start(), matcher.end()});
    var unnumbered = SIN_NUMERO.matcher(full);
    while (unnumbered.find()) starts.add(new int[] {unnumbered.start(1), unnumbered.end(1)});
    Set<Integer> stops = new HashSet<>();
    var closing = RESUELVE.matcher(full);
    while (closing.find()) {
      starts.add(new int[] {closing.start(), closing.end()});
      stops.add(closing.start());
    }
    starts.sort(Comparator.comparingInt(a -> a[0]));
    List<Titulo> titles = new ArrayList<>();
    for (int i = 0; i < starts.size(); i++) {
      int start = starts.get(i)[0],
          end = i + 1 < starts.size() ? starts.get(i + 1)[0] : full.length();
      if (stops.contains(start)) continue;
      String heading = full.substring(start, Math.min(end, start + 450));
      String n = ExpedienteParser.normalizar(heading).replaceAll("\\s+", " ");
      String field = null;
      if (n.matches(".*\\bpermiso(?:s)? ambiental(?:es)? sectorial(?:es)?\\b.*")
          && (n.contains("articulo")
              || n.contains("art.")
              || n.contains("resultan aplicables")
              || n.contains("siguientes permisos")
              || n.contains("contenidos tecnicos y formales")
              || n.contains("no requiere")
              || n.contains("no requerira")
              || n.contains("no resultan aplicables"))) field = "pas";
      else if (n.contains("descripcion del proyecto")
          || n.contains("objetivo del proyecto")
          || n.matches(
              ".*\\b(?:el )?proyecto\\b.*\\b(?:consiste|consistira|contempla|corresponde|se"
                  + " materializara)\\b.*"))
        field = "descripcion_proyecto";
      else if (n.matches(".*articulo 11.{0,60}ley (?:n[°ºo.]?\\s*)?19[.,]?300.*")
          || n.contains("impactos ambientales")
          || n.contains("medidas de mitigacion")
          || n.contains("plan de seguimiento de las variables")
          || n.contains("impactos ocasionados")) field = "impactos";
      if (field != null) titles.add(new Titulo(start, end, field, heading.strip()));
    }
    var result = new LinkedHashMap<String, Object>();
    result.put("algoritmo", ALGORITMO);
    for (String field : List.of("descripcion_proyecto", "impactos", "pas")) {
      List<Map<String, Object>> sections = new ArrayList<>();
      for (var title : titles)
        if (title.campo.equals(field)) {
          List<Map<String, Object>> refs = new ArrayList<>();
          for (var b : blocks)
            if (b.inicio < title.fin && b.fin > title.inicio)
              refs.add(
                  cita(
                      b,
                      Math.max(0, title.inicio - b.inicio),
                      Math.min(b.texto.length(), title.fin - b.inicio)));
          sections.add(Map.of("encabezado", title.titulo, "fragmentos", refs));
        }
      result.put(
          field,
          Map.of(
              "estado",
              sections.isEmpty()
                  ? "NO_DELIMITADO_REVISAR_RCA_COMPLETA"
                  : "EXTRAIDO_POR_CONSIDERANDOS_REVISAR",
              "secciones",
              sections,
              "validacion_humana",
              false));
    }
    List<Map<String, Object>> mentions = new ArrayList<>();
    Set<String> seen = new HashSet<>();
    var permisos = new PermisoExtractor();
    for (var b : blocks) {
      for (var m : permisos.extraer(b.texto))
        agregar(
            mentions, seen, b, m.articulo(), m.inicio(), m.fin(), m.reglamento(), "PAS_EXPLICITO");
      // Los encabezados de las tablas PAS suelen indicar sólo «Artículo 138», sin la sigla PAS.
      if (titles.stream()
          .anyMatch(t -> t.campo.equals("pas") && b.inicio < t.fin && b.fin > t.inicio)) {
        var articles = ARTICULO.matcher(b.texto);
        while (articles.find()) {
          int article = Integer.parseInt(articles.group(1));
          int start = Math.max(0, articles.start() - 100),
              end = Math.min(b.texto.length(), articles.end() + 300);
          // No todos los artículos del RSEIA son PAS. El régimen histórico exige evidencia
          // explícita.
          String context = ExpedienteParser.normalizar(b.texto.substring(start, end));
          boolean historical =
              context.matches("(?s).*(?:95\\s*/\\s*(?:2001|01)|95\\s+de\\s+2001).*");
          if (article >= 101 && article <= 160 || historical && article >= 68 && article <= 106)
            agregar(
                mentions,
                seen,
                b,
                articles.group(1),
                start,
                end,
                historical ? "DS 95/2001" : "NO_IDENTIFICADO",
                "ARTICULO_RSEIA_EN_SECCION_PAS");
        }
      }
    }
    result.put("menciones_pas", mentions);
    List<Map<String, Object>> regions = new ArrayList<>();
    for (var region : com.mundusTest.pptest.service.ProyectoSeiaFiltros.REGIONES) {
      if (region.codigo().equals("Interregional")) continue;
      String needle = ExpedienteParser.normalizar(region.nombre());
      if (region.codigo().equals("RM")) needle = "metropolitana";
      if (region.codigo().equals("VI")) needle = "higgins";
      for (var b : blocks) {
        String normalized = ExpedienteParser.normalizar(b.texto);
        int at = normalized.indexOf(needle);
        if (at >= 0) {
          // La cita conserva todo el bloque y evita transformar la mención en ubicación inferida.
          var reference = new LinkedHashMap<>(cita(b, 0, b.texto.length()));
          reference.put("codigo", region.codigo());
          reference.put("nombre", region.nombre());
          regions.add(reference);
          break;
        }
      }
    }
    result.put("menciones_region_rca", regions);
    result.put(
        "nota_pas",
        "PAS significa Permiso Ambiental Sectorial. Las menciones conservan su contexto, incluidas"
            + " negaciones; no acreditan otorgamiento sectorial final ni aplicabilidad por sí"
            + " solas.");
    result.put("paginas", compact);
    result.put(
        "cobertura",
        Map.of(
            "total_paginas_pdf",
            total,
            "paginas_procesadas",
            numbers.size(),
            "todas_las_paginas_procesadas",
            true,
            "paginas_ocr",
            ocr,
            "paginas_para_revisar_legibilidad",
            unreadable));
    result.put("validacion_humana", false);
    result.put("contiene_llm", false);
    result.put(
        "campos_sin_delimitar",
        List.of("descripcion_proyecto", "impactos", "pas").stream()
            .filter(f -> ((List<?>) ((Map<?, ?>) result.get(f)).get("secciones")).isEmpty())
            .toList());
    result.put(
        "nota_extraccion",
        "Texto completo de esta RCA, no de sus anexos ni de documentos referenciados. Apartados"
            + " detectados mecánicamente; revisar límites, tablas, mapas y OCR. Impactos incluye"
            + " efectos, medidas y seguimiento cuando sus considerandos son reconocibles.");
    return result;
  }

  /** Revalida las citas contra sus bloques completos antes de entregar el JSON. */
  @SuppressWarnings("unchecked")
  public static void verificar(Map<String, Object> data) {
    var pages = (List<Map<String, Object>>) data.get("paginas");
    int total = ((Number) ((Map<?, ?>) data.get("cobertura")).get("total_paginas_pdf")).intValue();
    Set<Integer> numbers = new HashSet<>();
    Map<String, String> original = new HashMap<>();
    for (var page : pages) {
      int number = ((Number) page.get("pagina_pdf")).intValue();
      if (number < 1 || number > total || !numbers.add(number))
        throw new IllegalStateException("Cobertura RCA inválida");
      for (var b : (List<Map<String, Object>>) page.get("bloques")) {
        String value = (String) b.get("texto");
        DatosIntegridad.verificarCita(
            value, 0, value.length(), value, (String) b.get("sha256_texto"));
        if (original.put(number + ":" + b.get("id"), value) != null)
          throw new IllegalStateException("Bloque RCA duplicado");
      }
    }
    if (numbers.size() != total) throw new IllegalStateException("Cobertura RCA incompleta");
    List<Map<String, Object>> refs = new ArrayList<>();
    for (String field : List.of("descripcion_proyecto", "impactos", "pas"))
      for (var section : (List<Map<String, Object>>) ((Map<?, ?>) data.get(field)).get("secciones"))
        refs.addAll((List<Map<String, Object>>) section.get("fragmentos"));
    refs.addAll((List<Map<String, Object>>) data.get("menciones_pas"));
    refs.addAll((List<Map<String, Object>>) data.getOrDefault("menciones_region_rca", List.of()));
    for (var ref : refs) {
      String value = original.get(ref.get("pagina_pdf") + ":" + ref.get("bloque_id"));
      if (value == null) throw new IllegalStateException("Cita RCA sin bloque de origen");
      DatosIntegridad.verificarCita(
          value,
          ((Number) ref.get("offset_inicio")).intValue(),
          ((Number) ref.get("offset_fin")).intValue(),
          (String) ref.get("texto"),
          (String) ref.get("sha256_texto"));
    }
  }

  private static void agregar(
      List<Map<String, Object>> list,
      Set<String> seen,
      Bloque b,
      String article,
      int start,
      int end,
      String law,
      String type) {
    if (!seen.add(b.id + ":" + article + ":" + start)) return;
    var item = new LinkedHashMap<>(cita(b, start, end));
    item.put("articulo", article);
    item.put("reglamento", law);
    item.put("tipo_mencion", type);
    item.put("estado_otorgamiento", "NO_DETERMINADO");
    list.add(item);
  }

  private static Map<String, Object> cita(Bloque b, int start, int end) {
    String quote = b.texto.substring(start, end);
    return Map.of(
        "pagina_pdf",
        b.pagina,
        "bloque_id",
        b.id,
        "offset_inicio",
        start,
        "offset_fin",
        end,
        "offset_unidad",
        "UTF-16",
        "texto",
        quote,
        "sha256_texto",
        sha(quote),
        "metodo",
        b.metodo,
        "alertas",
        b.alertas);
  }

  private static String sha(String text) {
    return DatosRepositorio.hash(text.getBytes(StandardCharsets.UTF_8));
  }
}

package com.mundusTest.pptest.service;

import com.mundusTest.pptest.config.SeiaApiConfig;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ProyectoSeiaService {

  private final RestClient clienteSeia;

  public ProyectoSeiaService(@Qualifier("seiaRestClient") RestClient clienteSeia) {
    this.clienteSeia = clienteSeia;
  }

  public Map<String, Object> buscarEnArea(
      double minLon, double minLat, double maxLon, double maxLat, String tipo, int limite) {
    return buscar(minLon, minLat, maxLon, maxLat, tipo, limite, null, null);
  }

  public Map<String, Object> buscar(
      Double minLon,
      Double minLat,
      Double maxLon,
      Double maxLat,
      String tipo,
      int limite,
      String region,
      Integer anio) {
    return buscar(minLon, minLat, maxLon, maxLat, tipo, limite, region, anio, null);
  }

  public Map<String, Object> buscar(
      Double minLon,
      Double minLat,
      Double maxLon,
      Double maxLat,
      String tipo,
      int limite,
      String region,
      Integer anio,
      String nombre) {
    String codigoRegion = ProyectoSeiaFiltros.region(region);
    String nombreBuscado = ProyectoSeiaFiltros.nombre(nombre);
    String where = ProyectoSeiaFiltros.where(codigoRegion, anio, nombreBuscado);
    String geometria =
        minLon == null
            ? null
            : String.format(Locale.ROOT, "%s,%s,%s,%s", minLon, minLat, maxLon, maxLat);

    List<Map<String, Object>> proyectos = new ArrayList<>();
    List<Map<String, Object>> detalleCapas = new ArrayList<>();
    List<String> tipos = tipo.equals("TODOS") ? List.of("DIA", "EIA") : List.of(tipo);

    for (String tipoActual : tipos) {
      int capa = tipoActual.equals("DIA") ? 2 : 1;
      int cantidadCapa = 0;
      int offset = 0;
      int lote = nombreBuscado == null ? limite : 100;
      boolean mas = false;
      do {
        Map<String, Object> respuesta = consultarCapa(capa, geometria, lote, offset, where);
        if (!(respuesta.get("features") instanceof List<?> features)) {
          throw new ResponseStatusException(
              HttpStatus.BAD_GATEWAY, "El SEA devolvió una respuesta sin la lista de proyectos.");
        }
        offset += features.size();
        mas =
            !features.isEmpty()
                && (features.size() >= lote
                    || Boolean.TRUE.equals(respuesta.get("exceededTransferLimit")));
        for (Object item : features) {
          if (!(item instanceof Map<?, ?> feature)) continue;
          if (nombreBuscado != null
              && (!(feature.get("attributes") instanceof Map<?, ?> attrs)
                  || !(attrs.get("NOMBRE_PROYECTO") instanceof String name)
                  || !ProyectoSeiaFiltros.coincideNombre(name, nombreBuscado))) continue;
          Map<String, Object> proyecto = new LinkedHashMap<>();
          proyecto.put("tipo", tipoActual);
          // Conservamos attributes y geometry originales del SEA.
          proyecto.put("attributes", feature.get("attributes"));
          proyecto.put("geometry", feature.get("geometry"));
          proyectos.add(proyecto);
          if (++cantidadCapa == limite) break;
        }
      } while (nombreBuscado != null && mas && cantidadCapa < limite && offset < 1000);

      Map<String, Object> resumenCapa = new LinkedHashMap<>();
      resumenCapa.put("tipo", tipoActual);
      resumenCapa.put("capa", capa);
      resumenCapa.put("obtenidos", cantidadCapa);
      resumenCapa.put("puede_haber_mas", cantidadCapa >= limite || mas);
      resumenCapa.put(
          "limite_revision_nombre",
          nombreBuscado != null && mas && cantidadCapa < limite && offset >= 1000);
      detalleCapas.add(resumenCapa);
    }

    Map<String, Object> area =
        minLon == null
            ? null
            : Map.of("minLon", minLon, "minLat", minLat, "maxLon", maxLon, "maxLat", maxLat);
    Map<String, Object> filtros = new LinkedHashMap<>();
    filtros.put("region", codigoRegion);
    filtros.put("anio", anio);
    filtros.put("nombre", nombreBuscado);
    filtros.put("estados", ProyectoSeiaFiltros.ESTADOS_BUSQUEDA);
    filtros.put("campo_anio", "FECHA_PRESENTACION");

    Map<String, Object> resultado = new LinkedHashMap<>();
    resultado.put("fuente", SeiaApiConfig.URL_BASE_SEIA);
    resultado.put("tipo_consulta", tipo);
    resultado.put("area", area);
    resultado.put("filtros", filtros);
    resultado.put("total_obtenidos", proyectos.size());
    resultado.put("limite_por_tipo", limite);
    resultado.put("capas", detalleCapas);
    resultado.put("proyectos", proyectos);
    return resultado;
  }

  /** Pagina por OBJECTID, nunca por nombre: distintas evaluaciones pueden llamarse igual. */
  public Map<String, Object> buscarCompleta(
      double minLon, double minLat, double maxLon, double maxLat) {
    String geometry = String.format(Locale.ROOT, "%s,%s,%s,%s", minLon, minLat, maxLon, maxLat);
    Map<String, Map<String, Object>> unique = new LinkedHashMap<>();
    List<Map<String, Object>> layers = new ArrayList<>();
    for (String type : List.of("DIA", "EIA")) {
      boolean more = true;
      int offset = 0;
      while (more && offset < 10000) {
        Map<String, Object> response =
            consultarCapa(type.equals("DIA") ? 2 : 1, geometry, 100, offset);
        if (!(response.get("features") instanceof List<?> features))
          throw new IllegalStateException("SEA sin features");
        int added = 0;
        for (Object item : features)
          if (item instanceof Map<?, ?> f && f.get("attributes") instanceof Map<?, ?> a) {
            String key = type + ":" + a.get("OBJECTID");
            if (!unique.containsKey(key)) {
              Map<String, Object> p = new LinkedHashMap<>();
              p.put("tipo", type);
              p.put("attributes", a);
              p.put("geometry", f.get("geometry"));
              unique.put(key, p);
              added++;
            }
          }
        offset += features.size();
        more = Boolean.TRUE.equals(response.get("exceededTransferLimit")) || features.size() == 100;
        if (features.isEmpty() || added == 0) {
          if (more) throw new IllegalStateException("La paginación SEA no avanzó");
          break;
        }
      }
      layers.add(Map.of("tipo", type, "obtenidos", offset, "incompleta", more));
    }
    return Map.of(
        "fuente",
        SeiaApiConfig.URL_BASE_SEIA,
        "area",
        Map.of("minLon", minLon, "minLat", minLat, "maxLon", maxLon, "maxLat", maxLat),
        "capas",
        layers,
        "proyectos",
        new ArrayList<>(unique.values()),
        "advertencia_geografica",
        "Puntos oficiales de referencia; no representan la huella ni el área de influencia del"
            + " proyecto.");
  }

  /** Valida nuevamente la selección contra la capa oficial EIA; no recibe URLs del navegador. */
  public Map<String, Object> obtenerEia(String id) {
    if (id == null || !id.matches("[0-9]{1,15}"))
      throw new IllegalArgumentException("Identificador de expediente inválido");
    var response = consultarCapa(1, null, 2, 0, "ID_EXPEDIENTE = " + id);
    if (!(response.get("features") instanceof List<?> features)
        || features.size() != 1
        || !(features.get(0) instanceof Map<?, ?> feature)
        || !(feature.get("attributes") instanceof Map<?, ?> attrs)
        || !(attrs.get("ID_EXPEDIENTE") instanceof Number number)
        || number.longValue() != Long.parseLong(id))
      throw new IllegalArgumentException(
          "El expediente " + id + " no se encontró en la capa oficial EIA");
    var result = new LinkedHashMap<String, Object>();
    result.put("tipo", "EIA");
    result.put("attributes", attrs);
    result.put("geometry", feature.get("geometry"));
    return result;
  }

  public record CandidatoDdp(String expediente, String nombre, String ingreso, String estado) {}

  public List<CandidatoDdp> candidatosDdp(String tipologia, LocalDate desde, int limite) {
    if (!tipologia.matches("[a-zñ]\\.(?:[0-9]{1,2})?"))
      throw new IllegalArgumentException("Tipología SEA inválida.");
    String where = "LETRA_TIPOLOGIA = '" + tipologia
        + "' AND ESTADO_EVALUACION IN ('Aprobado','En Calificación')"
        + " AND FECHA_PRESENTACION >= TIMESTAMP '" + desde + " 00:00:00'";
    List<CandidatoDdp> resultado = new ArrayList<>();
    for (int capa : List.of(2, 1)) {
      var respuesta = consultarCapa(capa, null, limite, 0, where,
          "FECHA_PRESENTACION DESC,OBJECTID DESC", false);
      if (!(respuesta.get("features") instanceof List<?> features))
        throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Catálogo SEA sin proyectos.");
      for (Object fila : features) {
        if (fila instanceof Map<?, ?> feature && feature.get("attributes") instanceof Map<?, ?> a
            && a.get("ID_EXPEDIENTE") instanceof Number id
            && a.get("NOMBRE_PROYECTO") instanceof String nombre
            && a.get("ESTADO_EVALUACION") instanceof String estado
            && ProyectoSeiaFiltros.ESTADOS_BUSQUEDA.contains(estado))
          resultado.add(new CandidatoDdp(Long.toString(id.longValue()), nombre,
              capa == 2 ? "DIA" : "EIA", estado));
      }
    }
    return resultado;
  }

  private Map<String, Object> consultarCapa(int capa, String geometria, int limite, int offset) {
    return consultarCapa(capa, geometria, limite, offset, "1=1");
  }

  @SuppressWarnings("unchecked")
  private Map<String, Object> consultarCapa(
      int capa, String geometria, int limite, int offset, String where) {
    return consultarCapa(capa, geometria, limite, offset, where, "OBJECTID", true);
  }

  @SuppressWarnings("unchecked")
  private Map<String, Object> consultarCapa(
      int capa, String geometria, int limite, int offset, String where,
      String orden, boolean devolverGeometria) {
    Map<String, Object> respuesta;
    try {
      respuesta =
          clienteSeia
              .get()
              .uri(
                  b -> {
                    b.pathSegment(String.valueOf(capa), "query").queryParam("where", where);
                    if (geometria != null)
                      b.queryParam("geometry", geometria)
                          .queryParam("geometryType", "esriGeometryEnvelope")
                          .queryParam("inSR", 4326)
                          .queryParam("spatialRel", "esriSpatialRelIntersects");
                    return b.queryParam("outSR", 4326)
                        .queryParam("outFields", "*")
                        .queryParam("returnGeometry", devolverGeometria)
                        .queryParam("resultRecordCount", limite)
                        .queryParam("resultOffset", offset)
                        .queryParam("orderByFields", orden)
                        .queryParam("f", "json")
                        .build();
                  })
              .retrieve()
              .body(Map.class);
    } catch (RestClientException ex) {
      throw new ResponseStatusException(
          HttpStatus.BAD_GATEWAY,
          "No se pudo consultar la API del SEA. Revisa la conexión o disponibilidad del servicio.",
          ex);
    }

    if (respuesta == null) {
      throw new ResponseStatusException(
          HttpStatus.BAD_GATEWAY, "La API del SEA devolvió una respuesta vacía.");
    }
    if (respuesta.containsKey("error")) {
      throw new ResponseStatusException(
          HttpStatus.BAD_GATEWAY, "La API del SEA reportó un error: " + respuesta.get("error"));
    }
    return respuesta;
  }
}

package com.mundusTest.pptest.service;

import java.text.Normalizer;
import java.time.Year;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Códigos REGION observados en las capas DIA y EIA del SEA. */
public final class ProyectoSeiaFiltros {
  public record Region(String codigo, String nombre) {}

  public static final List<String> ESTADOS_BUSQUEDA = List.of("Aprobado", "En Calificación");
  private static final String WHERE_ESTADOS =
      "ESTADO_EVALUACION IN ('Aprobado', 'En Calificación')";

  public static final List<Region> REGIONES =
      List.of(
          new Region("XV", "Arica y Parinacota"),
          new Region("I", "Tarapacá"),
          new Region("II", "Antofagasta"),
          new Region("III", "Atacama"),
          new Region("IV", "Coquimbo"),
          new Region("V", "Valparaíso"),
          new Region("RM", "Metropolitana de Santiago"),
          new Region("VI", "O’Higgins"),
          new Region("VII", "Maule"),
          new Region("XVI", "Ñuble"),
          new Region("VIII", "Biobío"),
          new Region("IX", "La Araucanía"),
          new Region("XIV", "Los Ríos"),
          new Region("X", "Los Lagos"),
          new Region("XI", "Aysén"),
          new Region("XII", "Magallanes y de la Antártica Chilena"),
          new Region("Interregional", "Interregional"));

  private ProyectoSeiaFiltros() {}

  public static int anioMaximo() {
    return Year.now(ZoneId.of("America/Santiago")).getValue();
  }

  public static String region(String value) {
    if (value == null || value.isBlank()) return null;
    return REGIONES.stream()
        .filter(r -> r.codigo().equalsIgnoreCase(value.trim()))
        .findFirst()
        .map(Region::codigo)
        .orElseThrow(
            () ->
                new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Región inválida. Usa un código del catálogo de regiones."));
  }

  public static String tipo(String value) {
    String result = value.trim().toUpperCase(Locale.ROOT);
    if (!List.of("TODOS", "DIA", "EIA").contains(result)) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "Tipo inválido. Valores permitidos: DIA, EIA o TODOS.");
    }
    return result;
  }

  public static void validarLimite(int limite) {
    if (limite < 1 || limite > 100)
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST,
          "El parámetro limite debe estar entre 1 y 100 (por tipo de proyecto).");
  }

  public static void validarArea(
      Double minLon, Double minLat, Double maxLon, Double maxLat, boolean obligatoria) {
    boolean alguna = minLon != null || minLat != null || maxLon != null || maxLat != null;
    if (!alguna && !obligatoria) return;
    if (minLon == null
        || minLat == null
        || maxLon == null
        || maxLat == null
        || !Double.isFinite(minLon)
        || !Double.isFinite(maxLon)
        || !Double.isFinite(minLat)
        || !Double.isFinite(maxLat)
        || minLon < -180
        || maxLon > 180
        || minLat < -90
        || maxLat > 90
        || minLon >= maxLon
        || minLat >= maxLat) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST,
          "Coordenadas inválidas. Informa las cuatro coordenadas con minLon < maxLon y minLat <"
              + " maxLat.");
    }
  }

  public static String where(String region, Integer anio) {
    String codigo = region(region);
    if (anio != null && (anio < 1990 || anio > anioMaximo())) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST,
          "El año de presentación debe estar entre 1990 y " + anioMaximo() + ".");
    }
    String result = WHERE_ESTADOS;
    if (codigo != null) result += " AND REGION = '" + codigo + "'";
    if (anio != null)
      result +=
          " AND FECHA_PRESENTACION >= TIMESTAMP '"
              + anio
              + "-01-01 00:00:00' AND FECHA_PRESENTACION < TIMESTAMP '"
              + (anio + 1)
              + "-01-01 00:00:00'";
    return result;
  }

  public static String nombre(String value) {
    if (value == null || value.isBlank()) return null;
    String text = value.strip().replaceAll("\\s+", " ");
    if (text.length() > 150 || text.codePoints().anyMatch(Character::isISOControl)) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "El nombre debe tener hasta 150 caracteres de texto.");
    }
    return text;
  }

  private static String textoBusqueda(String value) {
    return Normalizer.normalize(value.toUpperCase(Locale.ROOT), Normalizer.Form.NFD)
        .replaceAll("\\p{M}+", "");
  }

  public static boolean coincideNombre(String nombreProyecto, String busqueda) {
    if (busqueda == null) return true;
    String text = textoBusqueda(nombreProyecto);
    return Arrays.stream(textoBusqueda(busqueda).split(" ")).allMatch(text::contains);
  }

  public static String where(String region, Integer anio, String nombre) {
    String result = where(region, anio);
    String query = nombre(nombre);
    if (query == null) return result;
    // REPLACE no está disponible en el SEA. Preseleccionar variantes de vocales/ñ
    // y contrastar el texto normalizado antes del límite, paginando si hace falta.
    for (String word : textoBusqueda(query).split(" ")) {
      StringBuilder pattern = new StringBuilder();
      word.codePoints()
          .forEach(
              c -> {
                if ("AEIOUN".indexOf(c) >= 0) pattern.append('_');
                else if (c == '!' || c == '%' || c == '_') pattern.append('!').appendCodePoint(c);
                else if (c == '\'') pattern.append("''");
                else pattern.appendCodePoint(c);
              });
      result += " AND UPPER(NOMBRE_PROYECTO) LIKE '%" + pattern + "%' ESCAPE '!'";
    }
    return result;
  }

  public static Map<String, Object> catalogo() {
    return Map.of(
        "regiones",
        REGIONES,
        "anio_minimo",
        1990,
        "anio_maximo",
        anioMaximo(),
        "campo_anio",
        "FECHA_PRESENTACION",
        "descripcion_anio",
        "Año de presentación del proyecto al SEIA",
        "estados",
        ESTADOS_BUSQUEDA);
  }
}

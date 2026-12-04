package com.mundusTest.pptest.support.mundus;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Las 16 regiones de Chile con su nombre oficial, que es el que usa C2 en "regiones" (D19).
 *
 * <p>El buscador SEIA ({@code ProyectoSeiaFiltros}) identifica las regiones por código ("RM", "VIII")
 * con nombres abreviados ("O’Higgins", "Aysén") y una categoría "Interregional" que no es una región.
 * Aquí se deja la equivalencia nombre oficial → código SEIA, y los nombres abreviados del SEIA se
 * aceptan como alias, sin modificar el módulo del buscador.
 */
public final class RegionesChile {
  public record Region(String nombre, String codigoSeia, List<String> alias) {}

  public static final List<Region> REGIONES =
      List.of(
          new Region("Arica y Parinacota", "XV", List.of()),
          new Region("Tarapacá", "I", List.of()),
          new Region("Antofagasta", "II", List.of()),
          new Region("Atacama", "III", List.of()),
          new Region("Coquimbo", "IV", List.of()),
          new Region("Valparaíso", "V", List.of()),
          new Region(
              "Metropolitana de Santiago", "RM", List.of("Metropolitana", "Región Metropolitana")),
          new Region("Libertador General Bernardo O'Higgins", "VI", List.of("O'Higgins")),
          new Region("Maule", "VII", List.of()),
          new Region("Ñuble", "XVI", List.of()),
          new Region("Biobío", "VIII", List.of("Bío Bío", "Bío-Bío")),
          new Region("La Araucanía", "IX", List.of("Araucanía")),
          new Region("Los Ríos", "XIV", List.of()),
          new Region("Los Lagos", "X", List.of()),
          new Region("Aysén del General Carlos Ibáñez del Campo", "XI", List.of("Aysén", "Aisén")),
          new Region("Magallanes y de la Antártica Chilena", "XII", List.of("Magallanes")));

  private RegionesChile() {}

  /** Busca por nombre oficial o alias, sin distinguir mayúsculas, tildes ni el tipo de apóstrofo. */
  public static Optional<Region> buscar(String texto) {
    if (texto == null || texto.isBlank()) return Optional.empty();
    String buscado = plegar(texto);
    return REGIONES.stream()
        .filter(
            r ->
                plegar(r.nombre()).equals(buscado)
                    || r.alias().stream().anyMatch(a -> plegar(a).equals(buscado)))
        .findFirst();
  }

  /** Código de la región en las capas del SEIA (para cruzar con el buscador de proyectos). */
  public static Optional<String> codigoSeia(String nombre) {
    return buscar(nombre).map(Region::codigoSeia);
  }

  private static String plegar(String texto) {
    String sinTildes =
        Normalizer.normalize(texto.replace('’', '\''), Normalizer.Form.NFD).replaceAll("\\p{M}", "");
    return sinTildes.replace('-', ' ').replaceAll("\\s+", " ").trim().toLowerCase(Locale.ROOT);
  }
}

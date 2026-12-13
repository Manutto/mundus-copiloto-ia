package com.mundusTest.pptest.support.mundus;

import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** Catálogo SDI (catalogo_sdi.json) y estructura de la DdP (C1), cargados una vez al iniciar. */
@Component
public class CatalogoSdi {
  public record Campo(
      String codigo,
      String etiqueta,
      String bloque,
      String tipo,
      String unidad,
      String seccionDdp,
      String pas,
      boolean obligatorio,
      Integer largoMin,
      Integer largoMax) {}

  private final Map<String, Object> catalogo;
  private final Map<String, Object> estructura;
  private final Map<String, Campo> campos;
  private final Set<String> pas;

  public CatalogoSdi(JsonMapper mapper) {
    this.catalogo = leer(mapper, "/sdi/catalogo_sdi.json");
    this.estructura = leer(mapper, "/sdi/estructura_ddp.json");
    Map<String, Campo> porCodigo = new LinkedHashMap<>();
    Set<String> codigosPas = new LinkedHashSet<>();
    for (Map<String, Object> c : lista(catalogo, "campos")) {
      Campo campo =
          new Campo(
                  (String) c.get("codigo"),
                  (String) c.get("etiqueta"),
                  (String) c.get("bloque"),
                  (String) c.get("tipo"),
                  (String) c.get("unidad"),
                  (String) c.get("seccionDdp"),
                  (String) c.get("pas"),
                  Boolean.TRUE.equals(c.get("obligatorio")),
                  entero(c.get("largoMin")),
                  entero(c.get("largoMax")));
      porCodigo.put(campo.codigo(), campo);
      if (campo.pas() != null) codigosPas.add(campo.pas());
    }
    this.campos = Collections.unmodifiableMap(porCodigo);
    this.pas = Collections.unmodifiableSet(codigosPas);
  }

  public Campo campo(String codigo) {
    return campos.get(codigo);
  }

  public Iterable<Campo> campos() {
    return campos.values();
  }

  /** PAS que tienen requisitos en el catálogo ("138", "140", "142", "160"). */
  public Set<String> pas() {
    return pas;
  }

  public Map<String, Object> catalogo() {
    return catalogo;
  }

  public Map<String, Object> estructura() {
    return estructura;
  }

  @SuppressWarnings("unchecked")
  private static Map<String, Object> leer(JsonMapper mapper, String recurso) {
    try (InputStream in = CatalogoSdi.class.getResourceAsStream(recurso)) {
      if (in == null) throw new IllegalStateException("No se encontró " + recurso);
      return Collections.unmodifiableMap(mapper.readValue(in, Map.class));
    } catch (IOException e) {
      throw new IllegalStateException("No se pudo leer " + recurso, e);
    }
  }

  @SuppressWarnings("unchecked")
  private static List<Map<String, Object>> lista(Map<String, Object> mapa, String clave) {
    return (List<Map<String, Object>>) mapa.get(clave);
  }

  private static Integer entero(Object valor) {
    return valor instanceof Number n ? n.intValue() : null;
  }
}

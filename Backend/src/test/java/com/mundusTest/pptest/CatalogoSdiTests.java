package com.mundusTest.pptest;

import static org.junit.jupiter.api.Assertions.*;

import java.io.InputStream;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/**
 * Verifica la consistencia entre el catálogo SDI (catalogo_sdi.json) y el contrato C1
 * (estructura_ddp.json): cada seccionDdp existe en C1 y cada camposSdi de C1 existe en el catálogo.
 */
class CatalogoSdiTests {
  private static final Set<String> BLOQUES =
      Set.of(
          "DATOS_PROYECTO", "ANTECEDENTES", "CONSTRUCCION", "OPERACION", "CIERRE",
          "CONTINGENCIAS", "PAS_138", "PAS_140", "PAS_142", "PAS_160");
  private static final Set<String> TIPOS = Set.of("texto", "numero", "fecha", "archivo");

  private static List<Map<String, Object>> campos;
  private static List<Map<String, Object>> secciones;
  private static Map<String, Map<String, Object>> seccionPorCodigo;

  @BeforeAll
  static void cargar() throws Exception {
    campos = lista(leer("/sdi/catalogo_sdi.json"), "campos");
    secciones = lista(leer("/sdi/estructura_ddp.json"), "secciones");
    seccionPorCodigo = new HashMap<>();
    for (var s : secciones) {
      assertNull(seccionPorCodigo.put(texto(s, "codigo"), s), "codigo de sección repetido en C1");
    }
  }

  @Test
  void catalogoTiene79CamposUnicosConOrigenValido() {
    assertEquals(79, campos.size());
    Set<String> codigos = new HashSet<>();
    for (var c : campos) {
      assertTrue(codigos.add(texto(c, "codigo")), "codigo repetido: " + texto(c, "codigo"));
    }
    assertEquals(76, campos.stream().filter(c -> "SDI".equals(c.get("origen"))).count());
    assertEquals(3, campos.stream().filter(c -> "APP".equals(c.get("origen"))).count());
  }

  @Test
  void cadaCampoTieneBloqueTipoYEtiquetaValidos() {
    for (var c : campos) {
      String codigo = texto(c, "codigo");
      assertTrue(BLOQUES.contains(texto(c, "bloque")), codigo + ": bloque inválido");
      assertTrue(TIPOS.contains(texto(c, "tipo")), codigo + ": tipo inválido");
      assertFalse(texto(c, "etiqueta").isBlank(), codigo + ": sin etiqueta");
      assertFalse(texto(c, "descripcion").isBlank(), codigo + ": sin descripción");
      assertInstanceOf(Boolean.class, c.get("obligatorio"), codigo + ": obligatorio no es booleano");
      if (c.get("unidad") != null) {
        assertEquals("numero", c.get("tipo"), codigo + ": solo los campos numéricos llevan unidad");
      }
    }
  }

  @Test
  void seccionDdpNulaSoloEnCamposDeUnPas() {
    for (var c : campos) {
      String codigo = texto(c, "codigo");
      Object pas = c.get("pas");
      if (c.get("seccionDdp") == null) {
        assertNotNull(pas, codigo + ": seccionDdp null solo se acepta en campos de un PAS");
      }
      if (pas != null) {
        assertNull(c.get("seccionDdp"), codigo + ": un campo de PAS lleva seccionDdp null");
        assertEquals("PAS_" + pas, c.get("bloque"), codigo + ": el pas no coincide con el bloque");
      } else {
        assertFalse(texto(c, "bloque").startsWith("PAS_"), codigo + ": bloque PAS sin pas");
      }
    }
  }

  @Test
  void cadaSeccionDdpDelCatalogoExisteEnC1YLoReferencia() {
    for (var c : campos) {
      if (c.get("seccionDdp") == null) continue;
      String codigo = texto(c, "codigo");
      var seccion = seccionPorCodigo.get(texto(c, "seccionDdp"));
      assertNotNull(seccion, codigo + ": seccionDdp " + c.get("seccionDdp") + " no existe en C1");
      assertTrue(
          lista(seccion, "camposSdi").contains(codigo),
          codigo + ": la sección " + c.get("seccionDdp") + " no lo incluye en camposSdi");
    }
  }

  @Test
  void cadaCampoSdiDeC1ExisteEnElCatalogo() {
    Set<String> codigos = new HashSet<>();
    campos.forEach(c -> codigos.add(texto(c, "codigo")));
    for (var s : secciones) {
      for (Object campo : lista(s, "camposSdi")) {
        assertTrue(
            codigos.contains(campo),
            "C1 " + s.get("codigo") + ": camposSdi '" + campo + "' no existe en el catálogo");
      }
    }
  }

  @Test
  void estructuraC1EsCoherente() {
    for (var s : secciones) {
      String codigo = texto(s, "codigo");
      Object padre = s.get("padre");
      assertTrue(
          padre == null ? codigo.equals("1") : seccionPorCodigo.containsKey(padre),
          codigo + ": padre inexistente");
      assertEquals(
          s.get("codigoEia") == null, s.get("tituloEia") == null, codigo + ": codigoEia/tituloEia");
      if (Boolean.TRUE.equals(s.get("mvp"))) {
        assertNotNull(s.get("consultaBase"), codigo + ": una sección mvp necesita consultaBase");
      }
    }
  }

  private static Map<String, Object> leer(String recurso) throws Exception {
    try (InputStream in = CatalogoSdiTests.class.getResourceAsStream(recurso)) {
      assertNotNull(in, "no se encontró " + recurso);
      @SuppressWarnings("unchecked")
      Map<String, Object> datos = JsonMapper.builder().build().readValue(in, Map.class);
      return datos;
    }
  }

  @SuppressWarnings("unchecked")
  private static <T> List<T> lista(Map<String, Object> mapa, String clave) {
    return (List<T>) mapa.get(clave);
  }

  private static String texto(Map<String, Object> mapa, String clave) {
    Object valor = mapa.get(clave);
    assertInstanceOf(String.class, valor, "falta el texto '" + clave + "'");
    return (String) valor;
  }
}

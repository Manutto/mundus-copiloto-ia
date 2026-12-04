package com.mundusTest.pptest;

import static org.junit.jupiter.api.Assertions.*;

import com.mundusTest.pptest.service.guias.SeaPdfDescarga;
import java.io.IOException;
import java.lang.reflect.Method;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class SeaPdfDescargaTests {
  private Object metodo(String nombre, Class<?>[] tipos, Object... argumentos) throws Exception {
    Method metodo = SeaPdfDescarga.class.getDeclaredMethod(nombre, tipos);
    metodo.setAccessible(true);
    try {
      return metodo.invoke(null, argumentos);
    } catch (java.lang.reflect.InvocationTargetException error) {
      throw (Exception) error.getCause();
    }
  }

  @Test
  void normalizaHttpOficialAYBloqueaDominiosExternos() throws Exception {
    URI uri =
        (URI)
            metodo(
                "validarUrl",
                new Class[] {String.class},
                "https://www.sea.gob.cl/sites/default/files/documento.pdf");
    assertEquals("www.sea.gob.cl", uri.getHost());
    URI historica =
        (URI)
            metodo(
                "validarUrl",
                new Class[] {String.class},
                "http://www.sea.gob.cl/sites/default/files/imce/archivos/2017/12/19/guia_fase_construccion.pdf");
    assertEquals("https", historica.getScheme());
    assertEquals("www.sea.gob.cl", historica.getHost());
    assertEquals(
        "/sites/default/files/imce/archivos/2017/12/19/guia_fase_construccion.pdf",
        historica.getPath());
    assertEquals(
        "https://sea.gob.cl/documento.pdf",
        ((URI) metodo("validarUrl", new Class[] {String.class}, "http://sea.gob.cl/documento.pdf"))
            .toString());
    assertThrows(
        IOException.class,
        () ->
            metodo("validarUrl", new Class[] {String.class}, "http://sea.gob.cl:80/documento.pdf"));
    assertThrows(
        IOException.class,
        () ->
            metodo(
                "validarUrl",
                new Class[] {String.class},
                "https://sea.gob.cl.ejemplo.com/documento.pdf"));
    assertThrows(
        IOException.class,
        () -> metodo("validarUrl", new Class[] {String.class}, "https://localhost/documento.pdf"));
    assertThrows(
        IOException.class,
        () ->
            metodo(
                "validarUrl",
                new Class[] {String.class},
                "http://sea.gob.cl.ejemplo.com/documento.pdf"));
  }

  @Test
  void eliminaFragmentosPageSinAfectarRutaNiRestricciones() throws Exception {
    URI pdf =
        (URI)
            metodo(
                "validarUrl",
                new Class[] {String.class},
                "https://sea.gob.cl/sites/default/files/imce/archivos/2023/09/08/DT_Zonas-Saturadas_MP_2023.pdf#page=3");
    assertEquals(
        "https://sea.gob.cl/sites/default/files/imce/archivos/2023/09/08/DT_Zonas-Saturadas_MP_2023.pdf",
        pdf.toString());
    assertNull(pdf.getRawFragment());

    URI conEspacios =
        (URI)
            metodo(
                "validarUrl",
                new Class[] {String.class},
                "https://www.sea.gob.cl/sites/default/files/2024_Guia%20AI%20Ecoterrestre.pdf#page=4");
    assertEquals(
        "https://www.sea.gob.cl/sites/default/files/2024_Guia%20AI%20Ecoterrestre.pdf",
        conEspacios.toString());

    URI httpHistorico =
        (URI)
            metodo(
                "validarUrl",
                new Class[] {String.class},
                "http://www.sea.gob.cl/documento.pdf#page=5");
    assertEquals("https://www.sea.gob.cl/documento.pdf", httpHistorico.toString());

    assertThrows(
        IOException.class,
        () ->
            metodo(
                "validarUrl",
                new Class[] {String.class},
                "https://sea.gob.cl.ejemplo.com/documento.pdf#page=4"));
  }

  @Test
  void verificaCabeceraPdf() throws Exception {
    assertEquals(
        true,
        metodo(
            "tieneCabeceraPdf",
            new Class[] {byte[].class},
            (Object) "%PDF-1.7".getBytes(StandardCharsets.US_ASCII)));
    assertEquals(
        false,
        metodo(
            "tieneCabeceraPdf",
            new Class[] {byte[].class},
            (Object) "<html>error</html>".getBytes(StandardCharsets.US_ASCII)));
  }
}

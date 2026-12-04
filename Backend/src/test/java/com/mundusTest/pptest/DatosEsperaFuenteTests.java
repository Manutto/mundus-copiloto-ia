package com.mundusTest.pptest;

import static org.junit.jupiter.api.Assertions.*;

import com.mundusTest.pptest.service.datos.DatosHttp;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class DatosEsperaFuenteTests {
  @Test
  void respetaSegundosFechaYEsperaPorDefecto() {
    Instant now = Instant.parse("2026-10-20T00:00:00Z");
    assertEquals(now.plusSeconds(120), DatosHttp.reintento("120", now));
    assertEquals(now.plusSeconds(600), DatosHttp.reintento("Tue, 20 Oct 2026 00:10:00 GMT", now));
    assertEquals(now.plusSeconds(300), DatosHttp.reintento(null, now));
    assertEquals(now.plusSeconds(300), DatosHttp.reintento("inválido", now));
  }
}

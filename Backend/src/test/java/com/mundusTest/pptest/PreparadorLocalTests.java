package com.mundusTest.pptest;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.mundusTest.pptest.service.integracion.PreparadorLocalService;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.json.JsonMapper;

/** Prueba la ejecución de procesos sin requerir Python ni acceso a la red. */
class PreparadorLocalTests {

  @TempDir Path directorio;

  @Test
  void ejecutaProcesoConArgumentosUtf8YStderrSinBloqueoYLimpiaTemporales() throws Exception {
    var cliente =
        clienteConPrograma(
            """
            System.err.print("aviso ".repeat(30000));
            String ruta = java.util.Base64.getEncoder().encodeToString(
                args[0].getBytes(java.nio.charset.StandardCharsets.UTF_8));
            String json = "{\\"texto\\":\\"Descripción y región\\",\\"desde\\":" + args[1]
                + ",\\"hasta\\":" + args[2] + ",\\"ocr\\":" + args[3]
                + ",\\"ruta_base64\\":\\"" + ruta + "\\"}";
            System.out.write(json.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            """,
            20);

    Map<String, Object> resultado = cliente.extraer(new byte[] {1, 2, 3}, 2, 8, true);

    assertEquals("Descripción y región", resultado.get("texto"));
    assertEquals(2, resultado.get("desde"));
    assertEquals(8, resultado.get("hasta"));
    assertEquals(true, resultado.get("ocr"));
    String ruta =
        new String(
            Base64.getDecoder().decode((String) resultado.get("ruta_base64")),
            StandardCharsets.UTF_8);
    assertFalse(
        Files.exists(Path.of(ruta).getParent()), "Se deben eliminar PDF y salidas temporales.");
  }

  @Test
  void limitaElTiempoDeEjecucionYDetieneElProceso() throws Exception {
    var cliente = clienteConPrograma("Thread.sleep(30000);", 1);

    assertTimeoutPreemptively(
        Duration.ofSeconds(8),
        () -> {
          IOException error =
              assertThrows(IOException.class, () -> cliente.extraer(new byte[] {1}, 1, 1, true));
          assertTrue(error.getMessage().contains("tiempo máximo"));
        });
  }

  @Test
  void reportaSalidaFallidaConErrorAcotado() throws Exception {
    var cliente =
        clienteConPrograma(
            """
            System.err.print("OCR no disponible " + "detalle ".repeat(1000));
            System.exit(7);
            """,
            20);

    IOException error =
        assertThrows(IOException.class, () -> cliente.extraer(new byte[] {1}, 1, 1, true));

    assertTrue(error.getMessage().contains("código 7"));
    assertTrue(error.getMessage().contains("OCR no disponible"));
    assertTrue(error.getMessage().length() < 2100);
  }

  @Test
  void rechazaResultadoQueNoSeaUnObjetoJson() throws Exception {
    var cliente = clienteConPrograma("System.out.print(\"esto no es JSON\");", 20);

    assertThrows(IOException.class, () -> cliente.extraer(new byte[] {1}, 1, 1, false));
  }

  @Test
  void validaEntradaYRangoAntesDeEjecutar() throws Exception {
    var cliente = clienteConPrograma("throw new AssertionError(\"No debe ejecutarse\");", 20);

    assertThrows(IOException.class, () -> cliente.extraer(new byte[0], 1, 1, true));
    assertThrows(IOException.class, () -> cliente.extraer(null, 1, 1, true));
    assertThrows(IOException.class, () -> cliente.extraer(new byte[] {1}, 0, 1, true));
    assertThrows(IOException.class, () -> cliente.extraer(new byte[] {1}, 3, 2, true));
    assertThrows(
        IOException.class, () -> cliente.extraer(new byte[50 * 1024 * 1024 + 1], 1, 1, true));
  }

  @Test
  void informaScriptAusente() {
    var cliente =
        new PreparadorLocalService(
            java(),
            directorio.resolve("ausente.py").toString(),
            10,
            1,
            JsonMapper.builder().build());

    IOException error =
        assertThrows(IOException.class, () -> cliente.extraer(new byte[] {1}, 1, 1, false));

    assertTrue(error.getMessage().contains("PREPARADOR_SCRIPT"));
  }

  @Test
  void ejecutaExtractorRealSiSeConfiguraPython() throws Exception {
    String python = System.getenv("PREPARADOR_TEST_PYTHON");
    assumeTrue(python != null && !python.isBlank(), "Python real se habilita explícitamente.");
    Path script =
        Path.of(
                System.getenv()
                    .getOrDefault("PREPARADOR_TEST_SCRIPT", "../Preparador/extractor.py"))
            .toAbsolutePath();
    assumeTrue(Files.isRegularFile(script));

    byte[] pdf;
    try (var documento = new org.apache.pdfbox.pdmodel.PDDocument();
        var salida = new java.io.ByteArrayOutputStream()) {
      var pagina = new org.apache.pdfbox.pdmodel.PDPage();
      documento.addPage(pagina);
      try (var contenido = new org.apache.pdfbox.pdmodel.PDPageContentStream(documento, pagina)) {
        contenido.beginText();
        contenido.setFont(org.apache.pdfbox.pdmodel.font.PDType1Font.HELVETICA, 12);
        contenido.newLineAtOffset(40, 700);
        contenido.showText("Descripcion del proyecto. Region Metropolitana. RCA de prueba.");
        contenido.endText();
      }
      documento.save(salida);
      pdf = salida.toByteArray();
    }

    var cliente =
        new PreparadorLocalService(python, script.toString(), 60, 1, JsonMapper.builder().build());
    var resultado = cliente.extraer(pdf, 1, 1, false);

    assertEquals("mundus-datos-estructurados-v1", resultado.get("schema_version"));
    assertEquals(1, resultado.get("total_paginas_pdf"));
    assertEquals(false, resultado.get("contiene_llm"));
  }

  private PreparadorLocalService clienteConPrograma(String instrucciones, int timeout)
      throws IOException {
    Path script = directorio.resolve("ExtractorSimulado.java");
    Files.writeString(
        script,
        "class ExtractorSimulado { public static void main(String[] args) throws Exception {\n"
            + instrucciones
            + "\n} }",
        StandardCharsets.UTF_8);
    return new PreparadorLocalService(
        java(), script.toString(), timeout, 1, JsonMapper.builder().build());
  }

  private static String java() {
    String ejecutable = System.getProperty("os.name").startsWith("Windows") ? "java.exe" : "java";
    return Path.of(System.getProperty("java.home"), "bin", ejecutable).toString();
  }
}

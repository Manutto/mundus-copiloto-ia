package com.mundusTest.pptest.service.integracion;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

/** Ejecuta la lectura de PDF y OCR como proceso local del mismo backend. */
@Service
public class PreparadorLocalService {

  private static final Logger log = LoggerFactory.getLogger(PreparadorLocalService.class);
  private static final long MAX_PDF_BYTES = 50L * 1024 * 1024;
  private static final int MAX_RESULTADO_BYTES = 128 * 1024 * 1024;
  private static final long MAX_ERROR_BYTES = 1024 * 1024;

  private final String python;
  private final Path script;
  private final int timeoutSegundos;
  private final Semaphore procesos;
  private final JsonMapper mapper;

  public PreparadorLocalService(
      @Value("${datos.preparador.python:python}") String python,
      @Value("${datos.preparador.script:../Preparador/extractor.py}") String script,
      @Value("${datos.preparador.timeout-segundos:900}") int timeoutSegundos,
      @Value("${datos.preparador.max-procesos:1}") int maxProcesos,
      JsonMapper mapper) {

    if (python == null || python.isBlank() || script == null || script.isBlank()) {
      throw new IllegalArgumentException(
          "Configura el ejecutable Python y el script de extracción.");
    }
    if (timeoutSegundos < 1 || maxProcesos < 1) {
      throw new IllegalArgumentException(
          "El tiempo máximo y la cantidad de procesos deben ser positivos.");
    }

    this.python = python;
    this.script = Path.of(script).toAbsolutePath().normalize();
    this.timeoutSegundos = timeoutSegundos;
    this.procesos = new Semaphore(maxProcesos, true);
    this.mapper = mapper;
  }

  public Map<String, Object> extraer(byte[] pdf, int desde, int hasta, boolean ocr)
      throws IOException {
    validarSolicitud(pdf, desde, hasta);
    return ejecutar(pdf, script, List.of(Integer.toString(desde), Integer.toString(hasta),
        Boolean.toString(ocr)), null);
  }

  public Map<String, Object> seccionarDdp(byte[] pdf, Map<String, Object> solicitud)
      throws IOException {
    validarSolicitud(pdf, 1, 1);
    return ejecutar(pdf, script.resolveSibling("secciones_ddp.py"), List.of(), solicitud);
  }

  @SuppressWarnings("unchecked")
  private Map<String, Object> ejecutar(byte[] pdf, Path programa, List<String> opciones,
      Map<String, Object> solicitud) throws IOException {
    boolean adquirido = false;
    Path temporal = null;
    Process proceso = null;
    long limite = System.nanoTime() + TimeUnit.SECONDS.toNanos(timeoutSegundos);

    try {
      adquirido = procesos.tryAcquire(timeoutSegundos, TimeUnit.SECONDS);
      if (!adquirido) {
        throw new IOException("El procesamiento local está ocupado; vuelve a intentar más tarde.");
      }
      if (!Files.isRegularFile(programa)) {
        throw new IOException(
            "No se encontró el script de extracción local. Revisa PREPARADOR_SCRIPT.");
      }

      temporal = Files.createTempDirectory("mundus-extraccion-");
      Path entrada = temporal.resolve("entrada.pdf");
      Path salida = temporal.resolve("resultado.json");
      Path errores = temporal.resolve("errores.log");
      Files.write(entrada, pdf);

      var argumentos = new ArrayList<>(List.of(python, programa.toString()));
      if (solicitud != null) {
        Path contexto = temporal.resolve("solicitud.json");
        mapper.writeValue(contexto.toFile(), solicitud);
        argumentos.add(contexto.toString());
      }
      argumentos.add(entrada.toString());
      argumentos.addAll(opciones);
      ProcessBuilder comando = new ProcessBuilder(argumentos);
      comando.directory(programa.getParent().toFile());
      comando.redirectOutput(salida.toFile());
      comando.redirectError(errores.toFile());
      comando.environment().put("PYTHONIOENCODING", "utf-8");
      comando.environment().put("PYTHONUTF8", "1");
      comando.environment().put("PYTHONDONTWRITEBYTECODE", "1");
      comando.environment().put("OMP_THREAD_LIMIT", "1");

      proceso = comando.start();
      proceso.getOutputStream().close();
      esperarResultado(proceso, salida, errores, limite);

      if (proceso.exitValue() != 0) {
        throw new IOException(
            "Falló la extracción local (código "
                + proceso.exitValue()
                + "): "
                + resumenError(errores));
      }

      try (var entradaJson = Files.newInputStream(salida)) {
        byte[] resultado = entradaJson.readNBytes(MAX_RESULTADO_BYTES + 1);
        if (resultado.length > MAX_RESULTADO_BYTES) {
          throw new IOException("Resultado de extracción demasiado grande.");
        }
        try {
          Map<String, Object> datos = mapper.readValue(resultado, Map.class);
          if (datos == null) {
            throw new IOException("El extractor local no entregó un objeto JSON.");
          }
          return datos;
        } catch (RuntimeException error) {
          throw new IOException("El extractor local entregó una respuesta JSON inválida.", error);
        }
      }
    } catch (InterruptedException error) {
      Thread.currentThread().interrupt();
      throw new IOException("Se interrumpió el procesamiento local del PDF.", error);
    } finally {
      detenerProceso(proceso);
      limpiarTemporales(temporal);
      if (adquirido) {
        procesos.release();
      }
    }
  }

  private void validarSolicitud(byte[] pdf, int desde, int hasta) throws IOException {
    if (pdf == null || pdf.length == 0 || pdf.length > MAX_PDF_BYTES) {
      throw new IOException("El PDF debe contener datos y no superar 50 MiB.");
    }
    if (desde < 1 || hasta < desde || hasta > 5000 || hasta - desde >= 100) {
      throw new IOException("El rango de páginas solicitado no es válido.");
    }
  }

  private void esperarResultado(Process proceso, Path salida, Path errores, long limite)
      throws IOException, InterruptedException {

    while (true) {
      if (Files.size(salida) > MAX_RESULTADO_BYTES || Files.size(errores) > MAX_ERROR_BYTES) {
        throw new IOException("El procesamiento local excedió el tamaño máximo de salida.");
      }
      long restante = limite - System.nanoTime();
      if (restante <= 0) {
        throw new IOException("La extracción local superó el tiempo máximo configurado.");
      }
      if (proceso.waitFor(
          Math.min(restante, TimeUnit.MILLISECONDS.toNanos(100)), TimeUnit.NANOSECONDS)) {
        if (Files.size(salida) > MAX_RESULTADO_BYTES || Files.size(errores) > MAX_ERROR_BYTES) {
          throw new IOException("El procesamiento local excedió el tamaño máximo de salida.");
        }
        return;
      }
    }
  }

  private String resumenError(Path errores) throws IOException {
    try (var entrada = Files.newInputStream(errores)) {
      String texto = new String(entrada.readNBytes(2000), StandardCharsets.UTF_8).strip();
      return texto.isEmpty() ? "El proceso no entregó detalles." : texto;
    }
  }

  private void detenerProceso(Process proceso) {
    if (proceso == null || !proceso.isAlive()) {
      return;
    }
    // Incluye Tesseract si Python seguía ejecutándolo al cancelar o agotar el plazo.
    proceso.descendants().forEach(ProcessHandle::destroyForcibly);
    proceso.destroyForcibly();
    try {
      proceso.waitFor(2, TimeUnit.SECONDS);
    } catch (InterruptedException error) {
      Thread.currentThread().interrupt();
    }
  }

  private void limpiarTemporales(Path temporal) {
    if (temporal == null) {
      return;
    }
    try (var archivos = Files.walk(temporal)) {
      for (Path archivo : archivos.sorted(Comparator.reverseOrder()).toList()) {
        Files.deleteIfExists(archivo);
      }
    } catch (IOException error) {
      log.warn("No se pudo limpiar un directorio temporal de extracción: {}", temporal, error);
    }
  }
}

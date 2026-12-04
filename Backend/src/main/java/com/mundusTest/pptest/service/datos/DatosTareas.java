package com.mundusTest.pptest.service.datos;

import com.mundusTest.pptest.repository.datos.DatosRepositorio;
import jakarta.annotation.PreDestroy;
import java.util.*;
import java.util.concurrent.*;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Cola acotada: un solo PDF en proceso; los fallos y reinicios quedan visibles. */
@Service
public class DatosTareas {
  private final DatosRepositorio repo;
  private final ThreadPoolExecutor executor =
      new ThreadPoolExecutor(
          1,
          1,
          0,
          TimeUnit.SECONDS,
          new ArrayBlockingQueue<>(12),
          r -> {
            Thread t = new Thread(r, "datos-preparacion");
            t.setDaemon(true);
            return t;
          });

  public DatosTareas(DatosRepositorio repo) {
    this.repo = repo;
  }

  @EventListener(ApplicationReadyEvent.class)
  public void recuperar() {
    repo.interrumpirTareas();
    repo.excluirNavegacion();
    repo.recuperarEsperas();
    repo.recuperarDocumentosLimitados();
  }

  public synchronized Map<String, Object> crear(
      String type, Map<String, Object> params, Trabajo work) {
    if (executor.getQueue().remainingCapacity() == 0)
      throw new ResponseStatusException(
          HttpStatus.TOO_MANY_REQUESTS, "Cola llena; espera una tarea.");
    long id = Objects.requireNonNull(repo.crearTarea(type, repo.json(params)));
    executor.execute(
        () -> {
          try {
            avance(id, "Iniciando");
            Map<String, Object> result = work.ejecutar(id);
            repo.terminarTarea(
                Boolean.TRUE.equals(result.get("con_alertas")) ? "CON_ALERTAS" : "COMPLETADA",
                repo.json(result),
                id);
          } catch (Exception e) {
            repo.fallarTarea(mensaje(e), id);
          }
        });
    return Map.of("tarea_id", id, "estado", "EN_COLA");
  }

  public void avance(long id, String message) {
    repo.avanceTarea(message, id);
  }

  public List<Map<String, Object>> listar() {
    return repo.listarTareas();
  }

  public Map<String, Object> obtener(long id) {
    var rows = repo.obtenerTarea(id);
    if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    return rows.get(0);
  }

  public static String mensaje(Exception e) {
    String s = e.getMessage();
    return s == null ? e.getClass().getSimpleName() : s.substring(0, Math.min(1200, s.length()));
  }

  @PreDestroy
  public void cerrar() {
    executor.shutdownNow();
  }

  @FunctionalInterface
  public interface Trabajo {
    Map<String, Object> ejecutar(long id) throws Exception;
  }
}

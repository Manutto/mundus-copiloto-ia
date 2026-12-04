package com.mundusTest.pptest.service.guias;

import com.mundusTest.pptest.repository.guias.SeaPreparacionLoteRepositorio;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class SeaPreparacionLoteService {
  private final SeaPreparacionService preparacion;
  private final SeaPreparacionLoteRepositorio repositorio;
  private final ThreadPoolTaskExecutor executor;
  private final AtomicBoolean ocupado = new AtomicBoolean(false);

  public SeaPreparacionLoteService(
      SeaPreparacionService preparacion,
      SeaPreparacionLoteRepositorio repositorio,
      @Qualifier("seaPreparacionExecutor") ThreadPoolTaskExecutor executor) {
    this.preparacion = preparacion;
    this.repositorio = repositorio;
    this.executor = executor;
  }

  @EventListener(ApplicationReadyEvent.class)
  public void cerrarInterrumpidos() {
    repositorio.interrumpirIncompletos();
  }

  public Map<String, Object> iniciar(boolean forzar) {
    if (!ocupado.compareAndSet(false, true)) {
      throw new ResponseStatusException(
          HttpStatus.CONFLICT, "Ya se está ejecutando la preparación documental.");
    }
    long loteId = -1;
    try {
      List<Long> versiones = preparacion.versionesPendientes(forzar);
      long id = repositorio.crear(versiones.size());
      loteId = id;
      executor.execute(() -> ejecutar(id, versiones, forzar));
      return Map.of(
          "lote_id",
          id,
          "estado",
          "EN_PROCESO",
          "total",
          versiones.size(),
          "consultar",
          "/api/guias/preparacion/lotes/" + id);
    } catch (RuntimeException e) {
      if (loteId > 0) registrarFallo(loteId, e.getMessage());
      ocupado.set(false);
      throw e;
    }
  }

  private void ejecutar(long loteId, List<Long> versiones, boolean forzar) {
    int errores = 0;
    try {
      for (Long version : versiones) {
        try {
          Map<String, Object> resultado = preparacion.prepararVersion(version, forzar);
          boolean yaPreparada = "YA_PREPARADA".equals(resultado.get("estado"));
          repositorio.registrarResultado(loteId, yaPreparada);
        } catch (Exception e) {
          errores++;
          repositorio.registrarError(loteId, version, e.getMessage());
        }
      }
      repositorio.terminar(loteId, errores == 0 ? "COMPLETADO" : "COMPLETADO_CON_ERRORES");
    } catch (Exception e) {
      registrarFallo(loteId, e.getMessage());
    } finally {
      ocupado.set(false);
    }
  }

  private void registrarFallo(long loteId, String mensaje) {
    repositorio.registrarFallo(loteId, mensaje);
  }

  public Map<String, Object> estado(long id) {
    Map<String, Object> resultado = repositorio.obtener(id);
    if (resultado == null) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Lote no encontrado.");
    }
    return resultado;
  }
}

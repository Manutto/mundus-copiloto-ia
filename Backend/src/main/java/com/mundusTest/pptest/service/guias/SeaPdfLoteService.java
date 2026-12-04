package com.mundusTest.pptest.service.guias;

import com.mundusTest.pptest.repository.guias.SeaPdfLoteRepositorio;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Lote secuencial: una guía a la vez y sin bloquear la petición HTTP. */
@Service
public class SeaPdfLoteService {
  private static final Logger log = LoggerFactory.getLogger(SeaPdfLoteService.class);
  private final SeaPdfLoteRepositorio lotes;
  private final SeaPreparacionLoteService preparacion;
  private final SeaPdfIngestaService ingesta;
  private final ThreadPoolTaskExecutor executor;
  private final AtomicBoolean ejecutando = new AtomicBoolean(false);

  public SeaPdfLoteService(
      SeaPdfLoteRepositorio lotes,
      SeaPdfIngestaService ingesta,
      SeaPreparacionLoteService preparacion,
      @Qualifier("seaPdfLoteExecutor") ThreadPoolTaskExecutor executor) {
    this.lotes = lotes;
    this.ingesta = ingesta;
    this.preparacion = preparacion;
    this.executor = executor;
  }

  @EventListener(ApplicationReadyEvent.class)
  public void cerrarLotesInterrumpidos() {
    lotes.interrumpirIncompletos();
  }

  public boolean hayDocumentosPendientes() {
    return lotes.hayDocumentosPendientes();
  }

  public Map<String, Object> iniciar(String modoSolicitado) {
    String modo = modoSolicitado.trim().toUpperCase(Locale.ROOT);
    if (!modo.equals("PENDIENTES") && !modo.equals("VERIFICAR_TODOS")) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "modo debe ser PENDIENTES o VERIFICAR_TODOS");
    }
    if (!ejecutando.compareAndSet(false, true)) {
      throw new ResponseStatusException(
          HttpStatus.CONFLICT, "Ya existe una ingesta masiva ejecutándose. Consulta su progreso.");
    }
    long loteId = -1;
    try {
      List<SeaPdfLoteRepositorio.Documento> documentos = lotes.documentosPresentes();
      if (documentos.isEmpty()) {
        throw new ResponseStatusException(
            HttpStatus.CONFLICT, "El catálogo está vacío; sincroniza el Excel primero.");
      }
      loteId = lotes.crear(modo, documentos);
      long idEnCola = loteId;
      executor.execute(() -> ejecutar(idEnCola, modo, documentos));
      return Map.of(
          "estado",
          "EN_PROCESO",
          "lote_id",
          loteId,
          "modo",
          modo,
          "total",
          documentos.size(),
          "consultar",
          "/api/guias/pdf/lotes/" + loteId);
    } catch (RuntimeException e) {
      if (loteId != -1) lotes.falloGeneral(loteId, mensaje(e));
      ejecutando.set(false);
      throw e;
    }
  }

  private void ejecutar(
      long loteId, String modo, List<SeaPdfLoteRepositorio.Documento> documentos) {
    boolean errores = false;
    try {
      for (SeaPdfLoteRepositorio.Documento doc : documentos) {
        String estado;
        String mensaje = null;
        Long versionId = null;
        try {
          if (modo.equals("PENDIENTES") && lotes.hayActualAlDia(doc.tipo(), doc.id())) {
            estado = "YA_PROCESADO";
          } else {
            Map<String, Object> resultado = ingesta.procesar(doc.tipo(), doc.id());
            estado = String.valueOf(resultado.get("estado"));
            if (resultado.get("version_id") instanceof Number numero) {
              versionId = numero.longValue();
            }
          }
        } catch (ResponseStatusException e) {
          if (e.getStatusCode().value() == 422) {
            estado = "SIN_PDF";
          } else {
            estado = "ERROR";
            errores = true;
          }
          mensaje = mensaje(e);
        } catch (Exception e) {
          estado = "ERROR";
          errores = true;
          mensaje = mensaje(e);
        }
        lotes.resultado(loteId, doc, estado, mensaje, versionId);
      }
      lotes.terminar(loteId, errores);
      // La preparación ocurre en otro ejecutor, sin alterar el estado del lote PDF.
      // Si falla, permanece pendiente y es reintentable mediante el endpoint de preparación.
      try {
        preparacion.iniciar(false);
      } catch (Exception ex) {
        log.error("No se pudo iniciar la preparación posterior al lote PDF {}", loteId, ex);
      }
    } catch (Exception e) {
      lotes.falloGeneral(loteId, "Fallo general: " + mensaje(e));
    } finally {
      ejecutando.set(false);
    }
  }

  public List<Map<String, Object>> recientes(int limite) {
    return lotes.recientes(limite);
  }

  public Map<String, Object> obtener(long id) {
    return lotes.obtener(id);
  }

  public List<Map<String, Object>> detalles(long id, String estado, int limite) {
    return lotes.detalles(id, estado, limite);
  }

  private static String mensaje(Exception e) {
    String texto =
        e instanceof ResponseStatusException r && r.getReason() != null
            ? r.getReason()
            : e.getMessage();
    if (texto == null) return e.getClass().getSimpleName();
    texto = texto.replaceAll("[\\r\\n]+", " ");
    return texto.length() > 600 ? texto.substring(0, 600) : texto;
  }
}

package com.mundusTest.pptest.config;

import com.mundusTest.pptest.service.guias.SeaPdfLoteService;
import com.mundusTest.pptest.service.guias.SeaPreparacionLoteService;
import com.mundusTest.pptest.service.guias.SeaPreparacionService;
import com.mundusTest.pptest.service.guias.SeaSincronizacionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(
    name = "sea.guias.programacion-habilitada",
    havingValue = "true",
    matchIfMissing = true)
public class SeaActualizacionProgramada {
  private static final Logger log = LoggerFactory.getLogger(SeaActualizacionProgramada.class);
  private final SeaSincronizacionService service;
  private final SeaPdfLoteService pdfLotes;
  private final SeaPreparacionLoteService preparacionLotes;
  private final SeaPreparacionService preparacion;

  public SeaActualizacionProgramada(
      SeaSincronizacionService service,
      SeaPdfLoteService pdfLotes,
      SeaPreparacionLoteService preparacionLotes,
      SeaPreparacionService preparacion) {
    this.service = service;
    this.pdfLotes = pdfLotes;
    this.preparacionLotes = preparacionLotes;
    this.preparacion = preparacion;
  }

  @Scheduled(cron = "${sea.guias.cron}", zone = "${sea.guias.zona-horaria:America/Santiago}")
  public void sincronizar() {
    try {
      var resultado = service.sincronizarDesdeSea();
      log.info("Sincronización SEA completada: {}", resultado);
      // Comprueba PDFs ausentes o con metadatos nuevos, aunque la fecha del XLSX no varíe.
      if (pdfLotes.hayDocumentosPendientes()) {
        log.info(
            "Comenzando ingesta automática de PDFs pendientes: {}", pdfLotes.iniciar("PENDIENTES"));
      } else {
        log.info("Índice SEA revisado. No hay PDFs pendientes de verificación por metadatos.");
      }
    } catch (Exception e) {
      log.error("Error en sincronización automática del índice SEA", e);
    }
  }

  // Recuperación diaria de preparaciones pendientes por errores/reinicios, independiente del lote
  // PDF.
  @Scheduled(
      cron = "${sea.preparacion.cron:0 30 6 * * *}",
      zone = "${sea.guias.zona-horaria:America/Santiago}")
  public void prepararPendientes() {
    try {
      if (!preparacion.versionesPendientes(false).isEmpty()) {
        log.info("Preparación documental automática: {}", preparacionLotes.iniciar(false));
      }
    } catch (Exception e) {
      log.error("Error al iniciar preparación documental automática", e);
    }
  }

  // El PDF puede cambiar sin que se modifique el índice Excel: revisión semanal real de contenido.
  @Scheduled(
      cron = "${sea.pdf.verificacion-cron:0 0 5 * * SUN}",
      zone = "${sea.guias.zona-horaria:America/Santiago}")
  public void verificarPdfSemanales() {
    try {
      log.info(
          "Iniciando verificación semanal de archivos PDF del SEA: {}",
          pdfLotes.iniciar("VERIFICAR_TODOS"));
    } catch (Exception e) {
      log.error("No se pudo iniciar la verificación semanal de PDF", e);
    }
  }
}

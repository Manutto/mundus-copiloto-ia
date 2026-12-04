package com.mundusTest.pptest.repository.guias;

import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Estado persistente de los lotes; el servicio decide su ejecución y sus transiciones. */
@Repository
public class SeaPreparacionLoteRepositorio {
  private final JdbcTemplate jdbc;

  public SeaPreparacionLoteRepositorio(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  public void interrumpirIncompletos() {
    jdbc.update(
        """
        UPDATE sea_preparacion_lote SET estado='INTERRUMPIDO', finalizado_en=NOW(),
            mensaje='Proceso interrumpido por reinicio del backend'
        WHERE estado='EN_PROCESO'
        """);
  }

  public long crear(int total) {
    Long id =
        jdbc.queryForObject(
            "INSERT INTO sea_preparacion_lote(total) VALUES (?) RETURNING id", Long.class, total);
    if (id == null) {
      throw new IllegalStateException("No se pudo registrar el lote.");
    }
    return id;
  }

  public void registrarResultado(long loteId, boolean omitida) {
    jdbc.update(
        """
        UPDATE sea_preparacion_lote SET procesados=procesados+1,
            preparados=preparados+?, omitidos=omitidos+?
        WHERE id=?
        """,
        omitida ? 0 : 1,
        omitida ? 1 : 0,
        loteId);
  }

  public void registrarError(long loteId, long version, String mensaje) {
    jdbc.update(
        """
        UPDATE sea_preparacion_lote SET procesados=procesados+1,
            errores=errores+1, mensaje=LEFT(CONCAT(COALESCE(mensaje,''),
            ' version=', ?, ': ', ?, '; '),2000)
        WHERE id=?
        """,
        version,
        mensaje,
        loteId);
  }

  public void terminar(long loteId, String estado) {
    jdbc.update(
        "UPDATE sea_preparacion_lote SET estado=?, finalizado_en=NOW() WHERE id=?", estado, loteId);
  }

  public void registrarFallo(long loteId, String mensaje) {
    jdbc.update(
        "UPDATE sea_preparacion_lote SET estado='ERROR', finalizado_en=NOW(),mensaje=? WHERE id=?",
        mensaje,
        loteId);
  }

  public Map<String, Object> obtener(long id) {
    List<Map<String, Object>> filas =
        jdbc.queryForList(
            """
            SELECT id AS lote_id, estado, iniciado_en, finalizado_en, total,
                   procesados, preparados, omitidos, errores, mensaje
            FROM sea_preparacion_lote WHERE id=?
            """,
            id);
    return filas.isEmpty() ? null : filas.get(0);
  }
}

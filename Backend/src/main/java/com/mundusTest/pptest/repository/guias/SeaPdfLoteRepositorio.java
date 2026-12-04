package com.mundusTest.pptest.repository.guias;

import java.sql.Timestamp;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** Persistencia del progreso por lote y por documento. */
@Repository
public class SeaPdfLoteRepositorio {
  private final JdbcTemplate jdbc;

  public SeaPdfLoteRepositorio(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  public record Documento(String tipo, int id) {}

  public List<Documento> documentosPresentes() {
    return jdbc.query(
        """
        SELECT tipo_documento, id_documento FROM sea_documento
        WHERE presente_en_indice=true ORDER BY tipo_documento, id_documento
        """,
        (rs, i) -> new Documento(rs.getString(1), rs.getInt(2)));
  }

  @Transactional
  public long crear(String modo, List<Documento> documentos) {
    Long loteId =
        jdbc.queryForObject(
            """
            INSERT INTO sea_pdf_lote(modo, total) VALUES (?, ?) RETURNING id
            """,
            Long.class,
            modo,
            documentos.size());
    if (loteId == null) throw new IllegalStateException("No se pudo crear el lote.");
    jdbc.batchUpdate(
        """
        INSERT INTO sea_pdf_lote_detalle(lote_id,tipo_documento,id_documento)
        VALUES (?,?,?)
        """,
        documentos,
        100,
        (ps, d) -> {
          ps.setLong(1, loteId);
          ps.setString(2, d.tipo());
          ps.setInt(3, d.id());
        });
    return loteId;
  }

  /** Registra resultado y contadores atómicamente, sin perder errores de otros documentos. */
  @Transactional
  public void resultado(
      long loteId, Documento documento, String estado, String mensaje, Long versionId) {
    int filas =
        jdbc.update(
            """
            UPDATE sea_pdf_lote_detalle
            SET estado=?, mensaje=?, version_id=?, terminado_en=NOW()
            WHERE lote_id=? AND tipo_documento=? AND id_documento=? AND estado='PENDIENTE'
            """,
            estado,
            mensaje,
            versionId,
            loteId,
            documento.tipo(),
            documento.id());
    if (filas != 1)
      throw new IllegalStateException("Resultado duplicado o documento fuera de lote.");
    jdbc.update(
        """
        UPDATE sea_pdf_lote SET procesados=procesados+1,
            nuevas=nuevas+CASE WHEN ?='NUEVA_VERSION' THEN 1 ELSE 0 END,
            reutilizadas=reutilizadas+CASE WHEN ?='VERSION_REUTILIZADA' THEN 1 ELSE 0 END,
            sin_cambios=sin_cambios+CASE WHEN ?='SIN_CAMBIOS' THEN 1 ELSE 0 END,
            ya_procesados=ya_procesados+CASE WHEN ?='YA_PROCESADO' THEN 1 ELSE 0 END,
            sin_pdf=sin_pdf+CASE WHEN ?='SIN_PDF' THEN 1 ELSE 0 END,
            errores=errores+CASE WHEN ?='ERROR' THEN 1 ELSE 0 END
        WHERE id=?
        """,
        estado,
        estado,
        estado,
        estado,
        estado,
        estado,
        loteId);
  }

  public boolean hayActualAlDia(String tipo, int id) {
    Boolean existe =
        jdbc.queryForObject(
            """
            SELECT EXISTS (
                SELECT 1 FROM sea_pdf_version v
                JOIN sea_documento d ON d.tipo_documento=v.tipo_documento
                    AND d.id_documento=v.id_documento
                WHERE v.tipo_documento=? AND v.id_documento=?
                    AND v.es_actual=true AND v.verificado_en >= d.actualizado_en
            )
            """,
            Boolean.class,
            tipo,
            id);
    return Boolean.TRUE.equals(existe);
  }

  /** Nuevos registros o metadatos actualizados después de la última verificación de su PDF. */
  public boolean hayDocumentosPendientes() {
    Boolean pendiente =
        jdbc.queryForObject(
            """
            SELECT EXISTS (
                SELECT 1 FROM sea_documento d
                LEFT JOIN sea_pdf_version v ON v.tipo_documento=d.tipo_documento
                   AND v.id_documento=d.id_documento AND v.es_actual=true
                WHERE d.presente_en_indice=true
                  AND (v.id IS NULL OR v.verificado_en < d.actualizado_en)
            )
            """,
            Boolean.class);
    return Boolean.TRUE.equals(pendiente);
  }

  public void terminar(long loteId, boolean huboErrores) {
    jdbc.update(
        """
        UPDATE sea_pdf_lote SET estado=?, finalizado_en=NOW() WHERE id=?
        """,
        huboErrores ? "COMPLETADO_CON_ERRORES" : "COMPLETADO",
        loteId);
  }

  public void falloGeneral(long loteId, String mensaje) {
    jdbc.update(
        """
        UPDATE sea_pdf_lote SET estado='ERROR', mensaje=?, finalizado_en=NOW() WHERE id=?
        """,
        mensaje,
        loteId);
  }

  public void interrumpirIncompletos() {
    jdbc.update(
        """
        UPDATE sea_pdf_lote SET estado='INTERRUMPIDO', finalizado_en=NOW(),
            mensaje='El servidor se reinició antes de completar el lote.'
        WHERE estado='EN_PROCESO'
        """);
  }

  public Map<String, Object> obtener(long id) {
    List<Map<String, Object>> resultado =
        jdbc.query(
            """
            SELECT id, modo, estado, iniciado_en, finalizado_en, total,
                   procesados, nuevas, reutilizadas, sin_cambios, ya_procesados, sin_pdf,
                   errores, mensaje
            FROM sea_pdf_lote WHERE id=?
            """,
            (rs, row) -> {
              Map<String, Object> r = new LinkedHashMap<>();
              r.put("lote_id", rs.getLong("id"));
              r.put("modo", rs.getString("modo"));
              r.put("estado", rs.getString("estado"));
              r.put("iniciado_en", timestamp(rs.getTimestamp("iniciado_en")));
              r.put("finalizado_en", timestamp(rs.getTimestamp("finalizado_en")));
              for (String campo :
                  List.of(
                      "total",
                      "procesados",
                      "nuevas",
                      "reutilizadas",
                      "sin_cambios",
                      "ya_procesados",
                      "sin_pdf",
                      "errores")) {
                r.put(campo, rs.getInt(campo));
              }
              r.put("pendientes", rs.getInt("total") - rs.getInt("procesados"));
              r.put("mensaje", rs.getString("mensaje"));
              return r;
            },
            id);
    return resultado.isEmpty() ? null : resultado.get(0);
  }

  public List<Map<String, Object>> recientes(int limite) {
    return jdbc.queryForList(
        """
        SELECT id AS lote_id, modo, estado, iniciado_en, finalizado_en, total,
            procesados, nuevas, sin_cambios, ya_procesados, sin_pdf, errores
        FROM sea_pdf_lote ORDER BY id DESC LIMIT ?
        """,
        limite);
  }

  public List<Map<String, Object>> detalles(long loteId, String estado, int limite) {
    if (estado == null) {
      return jdbc.queryForList(
          """
          SELECT tipo_documento, id_documento, estado, mensaje, version_id, terminado_en
          FROM sea_pdf_lote_detalle WHERE lote_id=?
          ORDER BY tipo_documento, id_documento LIMIT ?
          """,
          loteId,
          limite);
    }
    return jdbc.queryForList(
        """
        SELECT tipo_documento, id_documento, estado, mensaje, version_id, terminado_en
        FROM sea_pdf_lote_detalle WHERE lote_id=? AND estado=?
        ORDER BY tipo_documento, id_documento LIMIT ?
        """,
        loteId,
        estado,
        limite);
  }

  private static String timestamp(Timestamp ts) {
    return ts == null ? null : ts.toInstant().toString();
  }
}

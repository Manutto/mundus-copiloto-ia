package com.mundusTest.pptest.repository.guias;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

/** Sólo lectura. Los reportes diferencian cobertura de ingesta y calidad del texto. */
@Repository
public class SeaPreparacionConsulta {
  private final JdbcTemplate jdbc;
  private final JsonMapper mapper;

  public SeaPreparacionConsulta(JdbcTemplate jdbc, JsonMapper mapper) {
    this.jdbc = jdbc;
    this.mapper = mapper;
  }

  public Map<String, Object> auditoria(String algoritmo) {
    Map<String, Object> r = new LinkedHashMap<>();
    r.put(
        "documentos_indice",
        valor("SELECT COUNT(*) FROM sea_documento WHERE presente_en_indice=true"));
    r.put(
        "pdf_actuales",
        valor(
            """
            SELECT COUNT(*) FROM sea_pdf_version v JOIN sea_documento d
            ON d.tipo_documento=v.tipo_documento AND d.id_documento=v.id_documento
            WHERE v.es_actual=true AND d.presente_en_indice=true
            """));
    r.put(
        "pdf_preparados",
        valor(
            """
SELECT COUNT(*) FROM sea_preparacion_version p JOIN sea_pdf_version v ON v.id=p.version_id
JOIN sea_documento d ON d.tipo_documento=v.tipo_documento AND d.id_documento=v.id_documento
WHERE v.es_actual AND d.presente_en_indice AND p.algoritmo=?
""",
            algoritmo));
    r.put(
        "totales_calidad",
        jdbc.queryForMap(
            """
SELECT COALESCE(SUM(p.total_paginas),0) AS paginas,
       COALESCE(SUM(p.paginas_sin_texto),0) AS paginas_sin_texto,
       COALESCE(SUM(p.paginas_texto_escaso),0) AS paginas_texto_escaso,
       COALESCE(SUM(p.paginas_alertas),0) AS paginas_con_alertas,
       COALESCE(SUM(p.total_fragmentos),0) AS fragmentos,
       COALESCE(SUM(p.caracteres_limpios),0) AS caracteres_limpios
FROM sea_preparacion_version p JOIN sea_pdf_version v ON v.id=p.version_id
JOIN sea_documento d ON d.tipo_documento=v.tipo_documento AND d.id_documento=v.id_documento
WHERE v.es_actual AND d.presente_en_indice AND p.algoritmo=?
""",
            algoritmo));
    r.put(
        "documentos_por_estado",
        jdbc.queryForList(
            """
SELECT p.estado, COUNT(*) AS cantidad FROM sea_preparacion_version p
JOIN sea_pdf_version v ON v.id=p.version_id
JOIN sea_documento d ON d.tipo_documento=v.tipo_documento AND d.id_documento=v.id_documento
WHERE v.es_actual AND d.presente_en_indice AND p.algoritmo=?
GROUP BY p.estado ORDER BY p.estado
""",
            algoritmo));
    r.put("algoritmo", algoritmo);
    r.put(
        "nota",
        "SIN_TEXTO y TEXTO_ESCASO son alertas heurísticas; revisar PDF antes de decidir OCR. "
            + "No se ha validado la extracción de tablas, imágenes ni mapas.");
    return r;
  }

  private int valor(String sql, Object... parametros) {
    Integer n = jdbc.queryForObject(sql, Integer.class, parametros);
    return n == null ? 0 : n;
  }

  public List<Map<String, Object>> documentos(int limite) {
    return jdbc.queryForList(
        """
        SELECT d.tipo_documento, d.id_documento, d.nombre,
               v.id AS version_id, v.procesado_en AS pdf_descargado_en,
               p.procesado_en AS preparado_en, p.estado,
               COALESCE(p.total_paginas,v.numero_paginas) AS paginas,
               p.paginas_sin_texto, p.paginas_texto_escaso,
               p.paginas_alertas, p.total_fragmentos AS fragmentos,
               p.caracteres_limpios
        FROM sea_documento d LEFT JOIN sea_pdf_version v ON
            v.tipo_documento=d.tipo_documento AND v.id_documento=d.id_documento AND v.es_actual
        LEFT JOIN sea_preparacion_version p ON p.version_id=v.id
        WHERE d.presente_en_indice=true
        ORDER BY p.paginas_sin_texto DESC NULLS LAST, d.tipo_documento,d.id_documento LIMIT ?
        """,
        limite);
  }

  public Map<String, Object> detalle(String tipo, int id) {
    List<Map<String, Object>> encontrados =
        jdbc.queryForList(
            """
            SELECT d.tipo_documento, d.id_documento, d.nombre, v.id AS version_id,
                   v.url_pdf, v.sha256_pdf, v.procesado_en AS pdf_descargado_en,
                   v.verificado_en, p.estado AS preparacion_estado,
                   p.algoritmo, p.procesado_en AS preparado_en,
                   p.total_paginas, p.paginas_sin_texto, p.paginas_texto_escaso,
                   p.paginas_alertas, p.total_fragmentos, p.caracteres_limpios
            FROM sea_documento d LEFT JOIN sea_pdf_version v ON
                v.tipo_documento=d.tipo_documento AND v.id_documento=d.id_documento AND v.es_actual
            LEFT JOIN sea_preparacion_version p ON p.version_id=v.id
            WHERE d.tipo_documento=? AND d.id_documento=?
            """,
            tipo,
            id);
    return encontrados.isEmpty() ? null : encontrados.get(0);
  }

  public List<Map<String, Object>> paginas(String tipo, int id, int desde, int limite) {
    return jdbc.query(
        """
        SELECT p.pagina, p.caracteres, p.alertas::text AS alertas_json, p.texto_limpio
        FROM sea_pagina_preparada p JOIN sea_pdf_version v ON v.id=p.version_id
        WHERE v.tipo_documento=? AND v.id_documento=? AND v.es_actual=true
          AND p.pagina>=? ORDER BY p.pagina LIMIT ?
        """,
        (rs, row) -> {
          Map<String, Object> r = new LinkedHashMap<>();
          r.put("pagina", rs.getInt("pagina"));
          r.put("caracteres", rs.getInt("caracteres"));
          r.put("alertas", mapper.readValue(rs.getString("alertas_json"), List.class));
          r.put("texto_limpio", rs.getString("texto_limpio"));
          return r;
        },
        tipo,
        id,
        desde,
        limite);
  }

  public List<Map<String, Object>> buscar(String consulta, int limite) {
    return jdbc.queryForList(
        """
        SELECT d.tipo_documento, d.id_documento, d.nombre,
               f.version_id, v.sha256_pdf, f.orden,
               f.pagina_inicio, f.pagina_fin,
               f.offset_inicio, f.offset_fin,
               LEFT(f.texto, 750) AS vista_previa,
               ts_rank(to_tsvector('spanish',f.texto), plainto_tsquery('spanish',?)) AS relevancia
        FROM sea_fragmento f JOIN sea_pdf_version v ON v.id=f.version_id
        JOIN sea_documento d ON d.tipo_documento=v.tipo_documento
             AND d.id_documento=v.id_documento
        WHERE v.es_actual AND d.presente_en_indice
          AND to_tsvector('spanish',f.texto) @@ plainto_tsquery('spanish',?)
        ORDER BY relevancia DESC, d.tipo_documento, d.id_documento, f.orden
        LIMIT ?
        """,
        consulta,
        consulta,
        limite);
  }

  public List<Map<String, Object>> fragmentos(String tipo, int id, int desdeOrden, int limite) {
    return jdbc.queryForList(
        """
        SELECT f.orden, f.pagina_inicio, f.pagina_fin,
               f.offset_inicio, f.offset_fin, f.texto, f.sha256_texto,
               f.algoritmo, f.version_id, v.sha256_pdf
        FROM sea_fragmento f JOIN sea_pdf_version v ON v.id=f.version_id
        WHERE v.tipo_documento=? AND v.id_documento=? AND v.es_actual=true
            AND f.orden >= ?
        ORDER BY f.orden LIMIT ?
        """,
        tipo,
        id,
        desdeOrden,
        limite);
  }
}

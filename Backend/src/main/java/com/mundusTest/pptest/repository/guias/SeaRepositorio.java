package com.mundusTest.pptest.repository.guias;

import com.mundusTest.pptest.entity.SeaDocumento;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

@Repository
public class SeaRepositorio {
  private final JdbcTemplate jdbc;
  private final JsonMapper mapper;

  public SeaRepositorio(JdbcTemplate jdbc, JsonMapper mapper) {
    this.jdbc = jdbc;
    this.mapper = mapper;
  }

  public long iniciar(String urlPagina) {
    return jdbc.queryForObject(
        """
        INSERT INTO sea_sincronizacion (estado, url_pagina)
        VALUES ('EN_PROCESO', ?) RETURNING id
        """,
        Long.class,
        urlPagina);
  }

  public void terminar(long id, String excelUrl, String shaExcel, Estadisticas e) {
    jdbc.update(
        """
        UPDATE sea_sincronizacion SET estado='OK', finalizada_en=NOW(),
        url_excel=?, sha256_excel=?, total=?, nuevos=?, actualizados=?, sin_cambios=?, ausentes=?
        WHERE id=?
        """,
        excelUrl,
        shaExcel,
        e.total(),
        e.nuevos(),
        e.actualizados(),
        e.sinCambios(),
        e.ausentes(),
        id);
  }

  public void error(long id, String mensaje) {
    jdbc.update(
        """
        UPDATE sea_sincronizacion SET estado='ERROR', finalizada_en=NOW(), mensaje=? WHERE id=?
        """,
        mensaje,
        id);
  }

  /** Ejecutar dentro de TransactionTemplate: es atómico si alguna fila falla. */
  public Estadisticas guardar(
      List<SeaDocumento> documentos, List<String> json, List<String> hashes) {
    Map<String, String> existentes = new HashMap<>();
    jdbc.query(
        "SELECT tipo_documento, id_documento, sha256_registro FROM sea_documento",
        rs -> {
          existentes.put(rs.getString(1) + ":" + rs.getInt(2), rs.getString(3));
        });
    jdbc.update("UPDATE sea_documento SET presente_en_indice=false");
    int nuevos = 0, actualizados = 0, sinCambios = 0;
    for (int i = 0; i < documentos.size(); i++) {
      SeaDocumento d = documentos.get(i);
      String clave = d.tipoDocumento() + ":" + d.idDocumento();
      String previo = existentes.get(clave);
      if (previo == null) nuevos++;
      else if (!previo.equals(hashes.get(i))) actualizados++;
      else sinCambios++;

      jdbc.update(
          """
          INSERT INTO sea_documento
          (tipo_documento, id_documento, nombre, vigencia, anio_publicacion,
           datos_json, sha256_registro, presente_en_indice)
          VALUES (?, ?, ?, ?, ?, CAST(? AS jsonb), ?, true)
          ON CONFLICT (tipo_documento, id_documento) DO UPDATE SET
              nombre = EXCLUDED.nombre,
              vigencia = EXCLUDED.vigencia,
              anio_publicacion = EXCLUDED.anio_publicacion,
              datos_json = EXCLUDED.datos_json,
              actualizado_en = CASE WHEN sea_documento.sha256_registro <> EXCLUDED.sha256_registro
                                   THEN NOW() ELSE sea_documento.actualizado_en END,
              sha256_registro = EXCLUDED.sha256_registro,
              presente_en_indice = true,
              revisado_en = NOW()
          """,
          d.tipoDocumento(),
          d.idDocumento(),
          d.nombre(),
          d.vigencia(),
          d.anioPublicacion(),
          json.get(i),
          hashes.get(i));
    }
    Integer ausentes =
        jdbc.queryForObject(
            "SELECT COUNT(*) FROM sea_documento WHERE NOT presente_en_indice", Integer.class);
    return new Estadisticas(
        documentos.size(), nuevos, actualizados, sinCambios, ausentes == null ? 0 : ausentes);
  }

  public Map<String, Object> resumen() {
    Map<String, Object> resultado = new LinkedHashMap<>();
    resultado.put(
        "total",
        jdbc.queryForObject(
            "SELECT COUNT(*) FROM sea_documento WHERE presente_en_indice", Integer.class));
    resultado.put(
        "por_tipo",
        jdbc.queryForList(
            """
            SELECT tipo_documento AS tipo, COUNT(*) AS cantidad FROM sea_documento
            WHERE presente_en_indice GROUP BY tipo_documento ORDER BY tipo_documento
            """));
    resultado.put(
        "por_vigencia",
        jdbc.queryForList(
            """
            SELECT COALESCE(vigencia, '') AS vigencia, COUNT(*) AS cantidad FROM sea_documento
            WHERE presente_en_indice GROUP BY vigencia ORDER BY vigencia
            """));
    resultado.put(
        "ausentes_del_indice",
        jdbc.queryForObject(
            "SELECT COUNT(*) FROM sea_documento WHERE NOT presente_en_indice", Integer.class));
    return resultado;
  }

  public List<Map<String, Object>> listar(String tipo, String vigencia, int limite) {
    // PostgreSQL no puede inferir el tipo de un parámetro JDBC nulo en "? IS NULL".
    // Agregamos únicamente los filtros realmente presentes (sin concatenar datos de usuario al
    // SQL).
    StringBuilder sql =
        new StringBuilder(
            """
            SELECT tipo_documento, id_documento, nombre, vigencia, anio_publicacion,
                   CAST(datos_json AS text) AS contenido,
                   presente_en_indice, actualizado_en
            FROM sea_documento
            WHERE presente_en_indice = true
            """);
    List<Object> parametros = new ArrayList<>();

    if (tipo != null && !tipo.isBlank()) {
      sql.append(" AND tipo_documento = ?");
      parametros.add(tipo);
    }
    if (vigencia != null && !vigencia.isBlank()) {
      sql.append(" AND LOWER(vigencia) = LOWER(?)");
      parametros.add(vigencia);
    }
    sql.append(" ORDER BY tipo_documento, id_documento LIMIT ?");
    parametros.add(limite);

    return jdbc.query(
        sql.toString(),
        (rs, row) -> {
          Map<String, Object> r = new LinkedHashMap<>();
          r.put("tipo_documento", rs.getString("tipo_documento"));
          r.put("id_documento", rs.getInt("id_documento"));
          r.put("datos", mapper.readValue(rs.getString("contenido"), Map.class));
          return r;
        },
        parametros.toArray());
  }

  public Map<String, Object> obtener(String tipo, int id) {
    List<Map<String, Object>> r =
        jdbc.query(
            """
            SELECT CAST(datos_json AS text) AS contenido,
                   presente_en_indice, actualizado_en, revisado_en
            FROM sea_documento WHERE tipo_documento=? AND id_documento=?
            """,
            (rs, row) -> {
              Map<String, Object> dato = new LinkedHashMap<>();
              dato.put("documento", mapper.readValue(rs.getString("contenido"), Map.class));
              dato.put("presente_en_indice", rs.getBoolean("presente_en_indice"));
              dato.put("actualizado_en", rs.getTimestamp("actualizado_en").toInstant().toString());
              dato.put("revisado_en", rs.getTimestamp("revisado_en").toInstant().toString());
              return dato;
            },
            tipo,
            id);
    return r.isEmpty() ? null : r.get(0);
  }

  public List<Map<String, Object>> historial(int limite) {
    return jdbc.queryForList(
        """
        SELECT id, iniciada_en, finalizada_en, estado, url_excel,
               total, nuevos, actualizados, sin_cambios, ausentes, mensaje
        FROM sea_sincronizacion ORDER BY id DESC LIMIT ?
        """,
        limite);
  }

  public record Estadisticas(
      int total, int nuevos, int actualizados, int sinCambios, int ausentes) {}
}

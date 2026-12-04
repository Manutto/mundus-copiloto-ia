package com.mundusTest.pptest.repository.mundus;

import com.mundusTest.pptest.dto.mundus.ProyectoResumenDTO;
import com.mundusTest.pptest.dto.mundus.ProyectoSdiDTO;
import com.mundusTest.pptest.dto.mundus.VersionResumenDTO;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

/**
 * Persistencia del proyecto Mundus. mundus_proyecto_version es de solo inserción: este repositorio
 * nunca la modifica ni la borra (y las RULE de schema.sql lo impiden aunque se intente).
 */
@Repository
public class ProyectoMundusRepositorio {
  private static final String REGIONES_DESDE_JSON = "ARRAY(SELECT jsonb_array_elements_text(?::jsonb))";
  private final JdbcTemplate jdbc;
  private final JsonMapper mapper;

  public ProyectoMundusRepositorio(JdbcTemplate jdbc, JsonMapper mapper) {
    this.jdbc = jdbc;
    this.mapper = mapper;
  }

  /** Crea la cabecera con version_actual = 1 y devuelve su id. */
  public long crear(ProyectoSdiDTO p, OffsetDateTime fecha) {
    return jdbc.queryForObject(
        "INSERT INTO mundus_proyecto(nombre,tipo_ingreso,tipologia_literal,regiones,version_actual,"
            + "creado_en,actualizado_en) VALUES(?,?,?,"
            + REGIONES_DESDE_JSON
            + ",1,?,?) RETURNING id",
        Long.class,
        p.nombre(),
        p.tipoIngreso(),
        p.tipologia().literal(),
        mapper.writeValueAsString(p.regiones()),
        fecha,
        fecha);
  }

  /** Versión vigente con la fila bloqueada hasta el fin de la transacción (evita dos v n+1). */
  public Optional<Integer> versionActualBloqueada(long id) {
    return jdbc
        .query(
            "SELECT version_actual FROM mundus_proyecto WHERE id=? FOR UPDATE",
            (rs, i) -> rs.getInt(1),
            id)
        .stream()
        .findFirst();
  }

  public void insertarVersion(ProyectoSdiDTO p) {
    jdbc.update(
        "INSERT INTO mundus_proyecto_version(proyecto_id,version,datos,motivo_cambio,creado_por,creado_en)"
            + " VALUES(?,?,?::jsonb,?,?,?)",
        p.proyectoId(),
        p.version(),
        mapper.writeValueAsString(p),
        p.motivoCambio(),
        p.creadoPor(),
        p.creadoEn());
  }

  /** Actualiza solo la cabecera (búsqueda y versión vigente); los datos viven en las versiones. */
  public void actualizarCabecera(ProyectoSdiDTO p) {
    jdbc.update(
        "UPDATE mundus_proyecto SET nombre=?,tipo_ingreso=?,tipologia_literal=?,regiones="
            + REGIONES_DESDE_JSON
            + ",version_actual=?,actualizado_en=? WHERE id=?",
        p.nombre(),
        p.tipoIngreso(),
        p.tipologia().literal(),
        mapper.writeValueAsString(p.regiones()),
        p.version(),
        p.creadoEn(),
        p.proyectoId());
  }

  public boolean existe(long id) {
    Integer n =
        jdbc.queryForObject("SELECT count(*) FROM mundus_proyecto WHERE id=?", Integer.class, id);
    return n != null && n > 0;
  }

  public List<ProyectoResumenDTO> listar() {
    return jdbc.query(
        "SELECT id,nombre,tipo_ingreso,tipologia_literal,regiones,version_actual,creado_en,actualizado_en"
            + " FROM mundus_proyecto ORDER BY actualizado_en DESC, id DESC",
        (rs, i) ->
            new ProyectoResumenDTO(
                rs.getLong("id"),
                rs.getString("nombre"),
                rs.getString("tipo_ingreso"),
                rs.getString("tipologia_literal"),
                regiones(rs),
                rs.getInt("version_actual"),
                rs.getObject("creado_en", OffsetDateTime.class),
                rs.getObject("actualizado_en", OffsetDateTime.class)));
  }

  public List<VersionResumenDTO> versiones(long id) {
    return jdbc.query(
        "SELECT version,motivo_cambio,creado_por,creado_en FROM mundus_proyecto_version"
            + " WHERE proyecto_id=? ORDER BY version",
        (rs, i) ->
            new VersionResumenDTO(
                rs.getInt("version"),
                rs.getString("motivo_cambio"),
                rs.getString("creado_por"),
                rs.getObject("creado_en", OffsetDateTime.class)),
        id);
  }

  public Optional<ProyectoSdiDTO> version(long id, int version) {
    return jdbc
        .query(
            "SELECT datos::text FROM mundus_proyecto_version WHERE proyecto_id=? AND version=?",
            (rs, i) -> mapper.readValue(rs.getString(1), ProyectoSdiDTO.class),
            id,
            version)
        .stream()
        .findFirst();
  }

  public Optional<ProyectoSdiDTO> vigente(long id) {
    return jdbc
        .query(
            "SELECT v.datos::text FROM mundus_proyecto p JOIN mundus_proyecto_version v"
                + " ON v.proyecto_id=p.id AND v.version=p.version_actual WHERE p.id=?",
            (rs, i) -> mapper.readValue(rs.getString(1), ProyectoSdiDTO.class),
            id)
        .stream()
        .findFirst();
  }

  /** Registra un texto rechazado por el sanitizador (solo campo, patrón y hash). */
  public void registrarRechazo(String campo, String patron, String sha256Texto) {
    jdbc.update(
        "INSERT INTO mundus_rechazo_entrada(campo,patron,sha256_texto) VALUES(?,?,?)",
        campo,
        patron,
        sha256Texto);
  }

  public long contarRechazos() {
    Long n = jdbc.queryForObject("SELECT count(*) FROM mundus_rechazo_entrada", Long.class);
    return n == null ? 0 : n;
  }

  private static List<String> regiones(ResultSet rs) throws SQLException {
    return Arrays.asList((String[]) rs.getArray("regiones").getArray());
  }
}

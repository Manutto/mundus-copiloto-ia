package com.mundusTest.pptest.repository.preinforme;

import com.mundusTest.pptest.dto.preinforme.MetricaModeloDTO;
import com.mundusTest.pptest.dto.preinforme.PreinformeDTO;
import com.mundusTest.pptest.dto.preinforme.SeccionGeneradaDTO;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

@Repository
public class PreinformeRepositorio {
    private final JdbcTemplate jdbc;
    private final JsonMapper mapper;

    public PreinformeRepositorio(JdbcTemplate jdbc, JsonMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    public long crear(long proyectoId, int proyectoVersion, int seccionesTotal,
                      String versionAgente) {
        return jdbc.queryForObject(
                "INSERT INTO mundus_preinforme"
                        + "(proyecto_id,proyecto_version,version,estado,secciones_total,version_agente)"
                        + " VALUES(?,?,(SELECT COALESCE(MAX(version),0)+1 FROM mundus_preinforme"
                        + " WHERE proyecto_id=?),'GENERANDO',?,?) RETURNING id",
                Long.class,
                proyectoId,
                proyectoVersion,
                proyectoId,
                seccionesTotal,
                versionAgente);
    }

    public void guardarSeccion(long preinformeId, int orden, SeccionGeneradaDTO s, BigDecimal costoUsd) {
        jdbc.update(
                "INSERT INTO mundus_preinforme_seccion(preinforme_id,orden,codigo,estado,contenido,modelo,"
                        + "uso_respaldo,tokens_entrada,tokens_salida,latencia_ms,costo_usd,evidencias_descartadas)"
                        + " VALUES(?,?,?,?,?::jsonb,?,?,?,?,?,?,?)",
                preinformeId,
                orden,
                s.codigo(),
                s.estado(),
                mapper.writeValueAsString(s),
                s.metadatos().modelo(),
                s.metadatos().usoRespaldo(),
                s.metadatos().tokensEntrada(),
                s.metadatos().tokensSalida(),
                (int) s.metadatos().latenciaMs(),
                costoUsd,
                s.metadatos().evidenciasDescartadas());
        jdbc.update(
                "UPDATE mundus_preinforme SET secciones_listas = secciones_listas + 1 WHERE id=?",
                preinformeId);
    }

    public void marcarEstado(long preinformeId, String estado) {
        jdbc.update("UPDATE mundus_preinforme SET estado=? WHERE id=?", estado, preinformeId);
    }

    public Optional<PreinformeDTO> buscar(long id) {
        List<SeccionGeneradaDTO> secciones =
                jdbc.query(
                        "SELECT contenido::text FROM mundus_preinforme_seccion WHERE preinforme_id=? ORDER BY orden",
                        (rs, i) -> mapper.readValue(rs.getString(1), SeccionGeneradaDTO.class),
                        id);
        return jdbc
                .query(
                        "SELECT id,proyecto_id,proyecto_version,version_agente,version,estado,secciones_total,secciones_listas"
                                + " FROM mundus_preinforme WHERE id=?",
                        (rs, i) ->
                                new PreinformeDTO(
                                        rs.getLong("id"),
                                        rs.getLong("proyecto_id"),
                                        rs.getInt("proyecto_version"),
                                        rs.getString("version_agente"),
                                        rs.getInt("version"),
                                        rs.getString("estado"),
                                        rs.getInt("secciones_total"),
                                        rs.getInt("secciones_listas"),
                                        secciones),

                        id)
                .stream()
                .findFirst();
    }

    public long contarCompletos() {
        Long n = jdbc.queryForObject("SELECT count(*) FROM mundus_preinforme WHERE estado='COMPLETO'", Long.class);
        return n == null ? 0 : n;
    }

    public List<MetricaModeloDTO> metricasPorModelo() {
        return jdbc.query(
                "SELECT s.modelo, count(*) AS n, COALESCE(avg(s.latencia_ms),0) AS lat,"
                        + " COALESCE(sum(s.tokens_entrada),0) AS tin, COALESCE(sum(s.tokens_salida),0) AS tout,"
                        + " COALESCE(sum(s.costo_usd),0) AS costo"
                        + " FROM mundus_preinforme_seccion s JOIN mundus_preinforme p ON p.id=s.preinforme_id"
                        + " WHERE p.estado='COMPLETO' GROUP BY s.modelo ORDER BY s.modelo",
                (rs, i) ->
                        new MetricaModeloDTO(
                                rs.getString("modelo"),
                                rs.getLong("n"),
                                rs.getDouble("lat"),
                                rs.getLong("tin"),
                                rs.getLong("tout"),
                                rs.getBigDecimal("costo")));
    }
}
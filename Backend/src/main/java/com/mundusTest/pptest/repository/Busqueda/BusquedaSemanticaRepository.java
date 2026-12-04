package com.mundusTest.pptest.repository.Busqueda; // <-- Ajusta la parte inicial según tu proyecto

import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import java.util.List;
import java.util.Map;

@Repository
public class BusquedaSemanticaRepository {

    private final JdbcTemplate jdbcTemplate;

    public BusquedaSemanticaRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public List<Map<String,Object>> buscarFragmentosSimilares(String vectorPregunta, int limite) {
        String sql = """
            SELECT 
                f.texto, 
                f.pagina_inicio as pagina,
                1 - (e.embedding <=> ?::vector) AS similitud 
            FROM fragmento_embedding e
            JOIN sea_fragmento f 
              ON e.sea_fragmento_version_id = f.version_id 
             AND e.sea_fragmento_orden = f.orden
            ORDER BY e.embedding <=> ?::vector
            LIMIT ?
        """;

        return jdbcTemplate.queryForList(sql, vectorPregunta, vectorPregunta, limite);
    }
}

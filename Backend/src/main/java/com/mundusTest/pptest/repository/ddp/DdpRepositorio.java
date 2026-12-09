package com.mundusTest.pptest.repository.ddp;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class DdpRepositorio {
  public record Documento(String expediente, String nombre, String tipologia, String ingreso,
      LocalDate fecha, String estado, String url, String sha, ByteArrayResource contenido,
      int indice, int detectadas, String fuente) {
    public Documento(String expediente, String nombre, String tipologia, String ingreso,
        LocalDate fecha, String estado, String url, String sha, byte[] pdf,
        int indice, int detectadas, String fuente) {
      this(expediente, nombre, tipologia, ingreso, fecha, estado, url, sha,
          new ByteArrayResource(pdf), indice, detectadas, fuente);
    }

    public byte[] pdf() {
      return contenido.getByteArray();
    }
  }

  public record Fragmento(String id, String seccion, int pagina, String texto, String json,
      boolean excluido) {}

  private final JdbcTemplate jdbc;

  public DdpRepositorio(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @Transactional
  public void guardar(Documento d, List<Fragmento> fragmentos) {
    long id = jdbc.queryForObject("""
        INSERT INTO ddp_documento (expediente, nombre, tipologia, forma_presentacion, fecha_ingreso,
            estado, url, sha256, pdf, secciones_indice, secciones_detectadas, fuente)
        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, CAST(? AS jsonb))
        ON CONFLICT (expediente, sha256) DO UPDATE SET estado = EXCLUDED.estado,
            nombre = EXCLUDED.nombre, tipologia = EXCLUDED.tipologia, url = EXCLUDED.url,
            secciones_indice = EXCLUDED.secciones_indice,
            secciones_detectadas = EXCLUDED.secciones_detectadas, fuente = EXCLUDED.fuente
        RETURNING id
        """, Long.class, d.expediente(), d.nombre(), d.tipologia(), d.ingreso(), d.fecha(),
        d.estado(), d.url(), d.sha(), d.pdf(), d.indice(), d.detectadas(), d.fuente());
    // La versión documental se conserva; la preparación del mismo PDF se puede repetir.
    jdbc.update("DELETE FROM ddp_fragmento WHERE documento_id = ?", id);
    jdbc.batchUpdate("""
        INSERT INTO ddp_fragmento (id, documento_id, seccion_ddp, pagina, texto, fragmento, excluido)
        VALUES (?, ?, ?, ?, ?, CAST(? AS jsonb), ?)
        """, fragmentos, 100, (ps, f) -> {
          ps.setString(1, f.id());
          ps.setLong(2, id);
          ps.setString(3, f.seccion());
          ps.setInt(4, f.pagina());
          ps.setString(5, f.texto());
          ps.setString(6, f.json());
          ps.setBoolean(7, f.excluido());
        });
  }

  public List<Map<String, Object>> listar(String tipologia) {
    return jdbc.queryForList("""
        SELECT id, expediente, nombre, tipologia, forma_presentacion, fecha_ingreso, estado, url,
               sha256, secciones_indice, secciones_detectadas
        FROM ddp_documento WHERE tipologia = ?
        ORDER BY fecha_ingreso DESC, id DESC
        """, tipologia);
  }
}

package com.mundusTest.pptest.service.guias;

import com.mundusTest.pptest.repository.guias.SeaPdfRepositorio;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/** Casos de consulta de versiones PDF y de sus páginas originales. */
@Service
public class SeaPdfConsultaService {
  private final SeaPdfRepositorio repositorio;

  public SeaPdfConsultaService(SeaPdfRepositorio repositorio) {
    this.repositorio = repositorio;
  }

  public Map<String, Object> versionActual(String tipo, int id) {
    return repositorio.versionActual(tipo, id);
  }

  public List<Map<String, Object>> listarVersiones(String tipo, int id) {
    return repositorio.listarVersiones(tipo, id);
  }

  public List<Map<String, Object>> paginasActuales(String tipo, int id, int desde, int limite) {
    return repositorio.paginasActuales(tipo, id, desde, limite);
  }

  public byte[] pdfActual(String tipo, int id) {
    return repositorio.pdfActual(tipo, id);
  }
}

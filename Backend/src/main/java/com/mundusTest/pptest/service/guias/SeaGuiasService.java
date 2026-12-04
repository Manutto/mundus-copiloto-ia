package com.mundusTest.pptest.service.guias;

import com.mundusTest.pptest.repository.guias.SeaRepositorio;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/** Consultas del catálogo: mantiene al controlador separado de la persistencia. */
@Service
public class SeaGuiasService {
  private final SeaRepositorio repositorio;

  public SeaGuiasService(SeaRepositorio repositorio) {
    this.repositorio = repositorio;
  }

  public Map<String, Object> resumen() {
    return repositorio.resumen();
  }

  public List<Map<String, Object>> historial(int limite) {
    return repositorio.historial(limite);
  }

  public List<Map<String, Object>> listar(String tipo, String vigencia, int limite) {
    return repositorio.listar(tipo, vigencia, limite);
  }

  public Map<String, Object> obtener(String tipo, int id) {
    return repositorio.obtener(tipo, id);
  }
}

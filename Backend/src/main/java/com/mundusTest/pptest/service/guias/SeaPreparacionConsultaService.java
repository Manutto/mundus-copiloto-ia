package com.mundusTest.pptest.service.guias;

import com.mundusTest.pptest.repository.guias.SeaPreparacionConsulta;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/** Consultas del estado de preparación y búsqueda léxica de las guías. */
@Service
public class SeaPreparacionConsultaService {
  private final SeaPreparacionConsulta repositorio;

  public SeaPreparacionConsultaService(SeaPreparacionConsulta repositorio) {
    this.repositorio = repositorio;
  }

  public Map<String, Object> auditoria() {
    return repositorio.auditoria(SeaTextoPreparador.ALGORITMO);
  }

  public List<Map<String, Object>> buscar(String consulta, int limite) {
    return repositorio.buscar(consulta, limite);
  }

  public List<Map<String, Object>> documentos(int limite) {
    return repositorio.documentos(limite);
  }

  public Map<String, Object> detalle(String tipo, int id) {
    return repositorio.detalle(tipo, id);
  }

  public List<Map<String, Object>> paginas(String tipo, int id, int desde, int limite) {
    return repositorio.paginas(tipo, id, desde, limite);
  }

  public List<Map<String, Object>> fragmentos(String tipo, int id, int desdeOrden, int limite) {
    return repositorio.fragmentos(tipo, id, desdeOrden, limite);
  }
}

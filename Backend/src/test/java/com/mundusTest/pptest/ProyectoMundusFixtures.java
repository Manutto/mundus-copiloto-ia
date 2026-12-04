package com.mundusTest.pptest;

import com.mundusTest.pptest.dto.mundus.CampoSdiDTO;
import com.mundusTest.pptest.dto.mundus.ProyectoSdiDTO;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;
import tools.jackson.databind.json.JsonMapper;

/** Proyecto LAT de ejemplo completo (todos los obligatorios) para las pruebas del módulo Mundus. */
final class ProyectoMundusFixtures {
  static final JsonMapper MAPPER = JsonMapper.builder().build();

  private ProyectoMundusFixtures() {}

  static String latJson() throws Exception {
    try (InputStream in =
        ProyectoMundusFixtures.class.getResourceAsStream("/mundus/proyecto-lat-completo.json")) {
      return new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
    }
  }

  static ProyectoSdiDTO lat() throws Exception {
    return MAPPER.readValue(latJson(), ProyectoSdiDTO.class);
  }

  /** Copia del proyecto con el campo indicado reemplazado. */
  static ProyectoSdiDTO conCampo(ProyectoSdiDTO p, String codigo, UnaryOperator<CampoSdiDTO> cambio) {
    List<CampoSdiDTO> campos = new ArrayList<>();
    for (CampoSdiDTO c : p.campos()) campos.add(c.codigo().equals(codigo) ? cambio.apply(c) : c);
    return conCampos(p, campos);
  }

  static ProyectoSdiDTO conCampos(ProyectoSdiDTO p, List<CampoSdiDTO> campos) {
    return new ProyectoSdiDTO(
        p.proyectoId(), p.version(), p.motivoCambio(), p.creadoPor(), p.creadoEn(), p.nombre(),
        p.tipoIngreso(), p.tipologia(), p.regiones(), p.comunas(), p.pasActivos(), campos);
  }

  static ProyectoSdiDTO conMotivo(ProyectoSdiDTO p, String motivo) {
    return new ProyectoSdiDTO(
        p.proyectoId(), p.version(), motivo, p.creadoPor(), p.creadoEn(), p.nombre(),
        p.tipoIngreso(), p.tipologia(), p.regiones(), p.comunas(), p.pasActivos(), p.campos());
  }

  static CampoSdiDTO disponible(CampoSdiDTO c, String valor) {
    return new CampoSdiDTO(c.codigo(), null, "DISPONIBLE", valor, null, null, null, c.observacion());
  }
}

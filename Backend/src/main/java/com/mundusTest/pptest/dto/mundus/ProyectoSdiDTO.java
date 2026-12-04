package com.mundusTest.pptest.dto.mundus;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * Proyecto SDI versionado (contrato C2). En una solicitud se ignoran proyectoId, version y creadoEn;
 * motivoCambio solo se exige al editar (PUT), porque la v1 siempre es CREACION (D20).
 */
public record ProyectoSdiDTO(
    Long proyectoId,
    Integer version,
    String motivoCambio,
    String creadoPor,
    OffsetDateTime creadoEn,
    @NotBlank @Size(max = 300) String nombre,
    @NotBlank @Pattern(regexp = "DIA|EIA", message = "debe ser DIA o EIA") String tipoIngreso,
    @NotNull @Valid TipologiaDTO tipologia,
    @NotEmpty List<@NotBlank String> regiones,
    @NotEmpty List<@NotBlank String> comunas,
    List<String> pasActivos,
    @NotNull List<@NotNull @Valid CampoSdiDTO> campos) {

  /** Devuelve una copia con los metadatos de versión que asigna el servidor. */
  public ProyectoSdiDTO conMetadatos(
      long id, int numeroVersion, String motivo, String autor, OffsetDateTime fecha) {
    return new ProyectoSdiDTO(
        id, numeroVersion, motivo, autor, fecha, nombre, tipoIngreso, tipologia, regiones, comunas,
        pasActivos, campos);
  }
}

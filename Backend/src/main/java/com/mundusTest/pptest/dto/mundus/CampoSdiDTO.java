package com.mundusTest.pptest.dto.mundus;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import java.time.LocalDate;

/**
 * Campo SDI de un proyecto (contrato C2). seccionDdp y unidad las fija el catálogo; si el cliente las
 * envía, el servidor las reemplaza. En los campos de tipo archivo, valor es el nombre del archivo.
 */
public record CampoSdiDTO(
    @NotBlank String codigo,
    String seccionDdp,
    @NotBlank
        @Pattern(regexp = "DISPONIBLE|PENDIENTE|NO_APLICA", message = "debe ser DISPONIBLE, PENDIENTE o NO_APLICA")
        String estado,
    String valor,
    String unidad,
    String responsable,
    LocalDate fechaEntrega,
    String observacion) {}

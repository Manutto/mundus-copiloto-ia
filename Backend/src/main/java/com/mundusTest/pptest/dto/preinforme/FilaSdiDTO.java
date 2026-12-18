package com.mundusTest.pptest.dto.preinforme;

import java.util.List;

public record FilaSdiDTO(
        String seccion,
        String dato,
        String observacion,
        String responsable,
        String plazo,
        String decision,
        Origen origen,
        List<FuenteRevisionDTO> fuentes) {
    public enum Origen {
        FORMULARIO("Formulario"),
        SUGERENCIA("Sugerencia por revisar"),
        REVISION_DOCUMENTADA("Revisión documentada"),
        ERROR_GENERACION("Error de generación");

        private final String etiqueta;

        Origen(String etiqueta) {
            this.etiqueta = etiqueta;
        }

        public String etiqueta() {
            return etiqueta;
        }
    }
}

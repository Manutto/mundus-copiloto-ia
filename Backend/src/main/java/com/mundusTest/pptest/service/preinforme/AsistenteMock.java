package com.mundusTest.pptest.service.preinforme;

import com.mundusTest.pptest.dto.preinforme.FaltanteDTO;
import com.mundusTest.pptest.dto.preinforme.MetadatosDTO;
import com.mundusTest.pptest.dto.preinforme.SeccionGeneradaDTO;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

@Component
@ConditionalOnProperty(name = "asistente.modo", havingValue = "mock", matchIfMissing = true)
public class AsistenteMock implements AsistentePort {

    @Override
    public SeccionGeneradaDTO redactar(String codigo, String titulo, String consulta,
                                       Map<String, Object> datosProyecto) {
        boolean hayDatos = datosProyecto != null && !datosProyecto.isEmpty();

        String estado = hayDatos ? "PARCIAL" : "SIN_INFORMACION";
        String texto = hayDatos
                ? "Borrador referencial de la sección " + titulo + "."
                : "[PENDIENTE: información de " + titulo + "]";
        List<FaltanteDTO> faltantes = hayDatos
                ? List.of()
                : List.of(new FaltanteDTO(titulo, "No informado en la SDI",
                "Definir " + titulo, "Titular"));

        return new SeccionGeneradaDTO(codigo, titulo, estado, texto, faltantes,
                List.of(), new MetadatosDTO("mock", false, 1200, 400, 150, 0));
    }
    @Override
    public String versionAgente() {
        return "mock-0.1.0";
    }
}

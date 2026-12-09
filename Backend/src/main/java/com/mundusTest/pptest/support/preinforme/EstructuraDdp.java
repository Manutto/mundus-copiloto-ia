package com.mundusTest.pptest.support.preinforme;

import com.mundusTest.pptest.dto.preinforme.SeccionEstructuraDTO;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
public class EstructuraDdp {
    private static final String RECURSO = "sdi/estructura_ddp.json";

    /** Raíz del archivo: { "secciones": [ ... ] }. */
    record Raiz(List<SeccionEstructuraDTO> secciones) {}

    private final List<SeccionEstructuraDTO> secciones;

    public EstructuraDdp(JsonMapper mapper) throws IOException {
        try (InputStream in = new ClassPathResource(RECURSO).getInputStream()) {
            Raiz raiz = mapper.readValue(in, Raiz.class);
            if (raiz == null || raiz.secciones() == null) {
                throw new IllegalStateException(RECURSO + ": no se encontró la lista 'secciones'.");
            }
            List<SeccionEstructuraDTO> ordenadas = new ArrayList<>(raiz.secciones());
            ordenadas.sort(Comparator.comparing(SeccionEstructuraDTO::codigo, EstructuraDdp::compararCodigos));
            this.secciones = List.copyOf(ordenadas);
        }
    }

    /** Secciones del MVP con consulta, que aplican al tipo de ingreso (DIA o EIA). */
    public List<SeccionEstructuraDTO> aplicables(String tipoIngreso) {
        return secciones.stream()
                .filter(SeccionEstructuraDTO::mvp)
                .filter(s -> s.consultaBase() != null && !s.consultaBase().isBlank())
                .filter(s -> s.aplicaA().contains(tipoIngreso))
                .toList();
    }

    static int compararCodigos(String a, String b) {
        int[] x = Arrays.stream(a.split("\\.")).mapToInt(Integer::parseInt).toArray();
        int[] y = Arrays.stream(b.split("\\.")).mapToInt(Integer::parseInt).toArray();
        for (int i = 0; i < Math.min(x.length, y.length); i++) {
            if (x[i] != y[i]) return Integer.compare(x[i], y[i]);
        }
        return Integer.compare(x.length, y.length);
    }
}

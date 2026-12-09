package com.mundusTest.pptest.service.preinforme;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CostoServiceTests {

    @TempDir Path dir;
    private CostoService costos;

    @BeforeEach
    void preparar() throws IOException {
        Path yaml = dir.resolve("precios.yaml");
        Files.writeString(yaml, """
                modelo_redaccion: modelo-prueba
                modelos:
                  - proveedor: prueba
                    modelo: modelo-prueba
                    entrada_por_millon: 1.00
                    salida_por_millon: 4.00
                """);
        costos = new CostoService(yaml.toString());
    }

    @Test
    void calculaTokensPorPrecioPorMillon() {
        // 1200 x 1.00 / 1e6 + 400 x 4.00 / 1e6 = 0.0028
        assertEquals(0, new BigDecimal("0.002800").compareTo(costos.calcular("modelo-prueba", 1200, 400)));
    }

    @Test
    void modeloSinPrecioUsaElModeloDeRedaccion() {
        assertEquals(0, new BigDecimal("0.002800").compareTo(costos.calcular("mock", 1200, 400)));
    }

    @Test
    void archivoInexistenteFalla() {
        assertThrows(IllegalStateException.class,
                () -> new CostoService(dir.resolve("no-existe.yaml").toString()));
    }

    @Test
    void elYamlRealDelRepoSeLee() {
        // surefire corre con el directorio de trabajo en Backend/
        CostoService real = new CostoService("../eval/precios.yaml");
        assertEquals(1, real.calcular("cualquiera", 1_000_000, 0).compareTo(BigDecimal.ZERO));
    }
}

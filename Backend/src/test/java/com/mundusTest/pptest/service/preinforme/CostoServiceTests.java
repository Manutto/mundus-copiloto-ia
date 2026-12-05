package com.mundusTest.pptest.service.preinforme;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;

class CostoServiceTests {

    private final CostoService costos =
            new CostoService(
                    new ByteArrayResource("mock.entrada=1.00\nmock.salida=4.00\n".getBytes(StandardCharsets.UTF_8)));

    @Test
    void calculaTokensPorPrecioPorMillon() {
        // 1200 x 1.00 / 1e6 + 400 x 4.00 / 1e6 = 0.0028
        assertEquals(0, new BigDecimal("0.002800").compareTo(costos.calcular("mock", 1200, 400)));
    }

    @Test
    void modeloSinPrecioCuestaCero() {
        assertEquals(0, BigDecimal.ZERO.compareTo(costos.calcular("local", 5000, 2000)));
    }
}

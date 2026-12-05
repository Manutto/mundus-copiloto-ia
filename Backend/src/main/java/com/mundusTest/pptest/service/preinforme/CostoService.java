package com.mundusTest.pptest.service.preinforme;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Properties;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;

@Service
public class CostoService {
    private static final BigDecimal MILLON = BigDecimal.valueOf(1_000_000);
    private final Properties precios = new Properties();

    public CostoService(@Value("classpath:precios_llm.properties") Resource recurso) {
        try (InputStream in = recurso.getInputStream()) {
            precios.load(in);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Costo = tokens de entrada x precio de entrada + tokens de salida x precio de salida. */
    public BigDecimal calcular(String modelo, int tokensEntrada, int tokensSalida) {
        BigDecimal entrada = precio(modelo, "entrada").multiply(BigDecimal.valueOf(tokensEntrada));
        BigDecimal salida = precio(modelo, "salida").multiply(BigDecimal.valueOf(tokensSalida));
        return entrada.add(salida).divide(MILLON, 6, RoundingMode.HALF_UP);
    }

    private BigDecimal precio(String modelo, String tipo) {
        String valor = precios.getProperty(modelo + "." + tipo);
        return valor == null ? BigDecimal.ZERO : new BigDecimal(valor.trim());
    }
}
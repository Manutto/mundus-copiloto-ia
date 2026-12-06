package com.mundusTest.pptest.service.preinforme;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.yaml.snakeyaml.Yaml;

@Service
public class CostoService {
    private static final BigDecimal MILLON = BigDecimal.valueOf(1_000_000);

    private final Map<String, BigDecimal[]> precios = new HashMap<>();
    private final String modeloPorDefecto;

    @SuppressWarnings("unchecked")
    public CostoService(@Value("${mundus.precios.ruta:../eval/precios.yaml}") String ruta) {
        try (InputStream in = Files.newInputStream(Path.of(ruta))) {
            Map<String, Object> raiz = new Yaml().load(in);
            this.modeloPorDefecto = (String) raiz.get("modelo_redaccion");
            for (Map<String, Object> m : (List<Map<String, Object>>) raiz.get("modelos")) {
                precios.put((String) m.get("modelo"), new BigDecimal[] {
                    decimal(m.get("entrada_por_millon")),
                    decimal(m.get("salida_por_millon"))});
            }
        } catch (IOException e) {
            throw new IllegalStateException("No se pudo leer " + ruta, e);
        }
        if (!precios.containsKey(modeloPorDefecto)) {
            throw new IllegalStateException("modelo_redaccion no está en la lista de modelos: " + modeloPorDefecto);
        }
    }

    /** Costo = tokens de entrada x precio de entrada + tokens de salida x precio de salida (USD por millón). */
    public BigDecimal calcular(String modelo, int tokensEntrada, int tokensSalida) {
        BigDecimal[] p = precios.getOrDefault(modelo, precios.get(modeloPorDefecto));
        BigDecimal entrada = p[0].multiply(BigDecimal.valueOf(tokensEntrada));
        BigDecimal salida = p[1].multiply(BigDecimal.valueOf(tokensSalida));
        return entrada.add(salida).divide(MILLON, 6, RoundingMode.HALF_UP);
    }

    private static BigDecimal decimal(Object valor) {
        return new BigDecimal(String.valueOf(valor));
    }
}
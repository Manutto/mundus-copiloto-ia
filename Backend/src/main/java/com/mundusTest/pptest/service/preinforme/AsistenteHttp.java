package com.mundusTest.pptest.service.preinforme;

import com.mundusTest.pptest.dto.preinforme.SeccionGeneradaDTO;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
@Primary
@ConditionalOnProperty(name = "mundus.asistente.url")
public class AsistenteHttp implements AsistentePort {
    private final RestClient cliente;

    public AsistenteHttp(@Value("${mundus.asistente.url}") String url) {
        var fabrica = new SimpleClientHttpRequestFactory();
        fabrica.setConnectTimeout(Duration.ofSeconds(5));
        fabrica.setReadTimeout(Duration.ofMinutes(5));
        cliente = RestClient.builder().baseUrl(url).requestFactory(fabrica).build();
    }

    @Override
    public SeccionGeneradaDTO redactar(String codigo, String titulo, String consulta, Map<String, Object> datos) {
        return redactar(codigo, titulo, consulta, datos, "DIA", "", List.of(), null);
    }

    @Override
    public SeccionGeneradaDTO redactar(String codigo, String titulo, String consulta, Map<String, Object> datos,
                                     String tipoIngreso, String proyecto, List<Pendiente> pendientes,
                                     ComparableDdp comparable) {
        String texto = datos.entrySet().stream()
                .map(e -> e.getKey().replace('_', ' ') + ": " + e.getValue())
                .collect(Collectors.joining("\n"));
        var cuerpo = new LinkedHashMap<String, Object>(Map.of("codigo", codigo, "titulo", titulo, "proyecto",
                proyecto, "tipoIngreso", tipoIngreso, "datosSdi", texto, "camposPendientes", pendientes));
        if (comparable != null) {
            cuerpo.put("comparables", Map.of("consulta", consulta, "nombreProyecto", comparable.nombreProyecto(),
                    "tipologia", comparable.tipologia(), "descripcionTipologia", comparable.descripcionTipologia()));
        }
        return Objects.requireNonNull(cliente.post().uri("/llm/redactar-seccion")
                .contentType(MediaType.APPLICATION_JSON).body(cuerpo)
                .retrieve().body(SeccionGeneradaDTO.class));
    }

    @Override
    public String versionAgente() {
        return "asistente-http";
    }
}

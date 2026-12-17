package com.mundusTest.pptest.service.preinforme;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.mundusTest.pptest.dto.preinforme.SeccionGeneradaDTO;
import com.mundusTest.pptest.support.mundus.CatalogoSdi;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

@Component
@ConditionalOnProperty(name = "asistente.modo", havingValue = "http")
public class AsistenteHttp implements AsistentePort {
    private final RestClient cliente;
    private final CatalogoSdi catalogo;

    public AsistenteHttp(@Value("${asistente.url}") String url,
                         @Value("${asistente.timeout-segundos:90}") long timeoutSegundos,
                         CatalogoSdi catalogo) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(timeoutSegundos));
        this.cliente = RestClient.builder().baseUrl(url).requestFactory(factory).build();
        this.catalogo = catalogo;
    }

    @Override
    public String versionAgente() {
        VersionRespuesta respuesta;
        try {
            respuesta = cliente.get().uri("/version").retrieve().body(VersionRespuesta.class);
        } catch (RestClientException e) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "No se pudo consultar la versión del Asistente.", e);
        }
        if (respuesta == null || respuesta.version() == null || respuesta.version().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "El Asistente devolvió una versión vacía.");
        }
        return respuesta.version();
    }

    @Override
    public SeccionGeneradaDTO redactar(Solicitud solicitud) {
        String datos = solicitud.datosSdi().entrySet().stream()
                .map(c -> c.getKey() + ": " + c.getValue())
                .collect(Collectors.joining("\n"));

        List<Pendiente> pendientes = solicitud.camposPendientes().stream()
                .map(c -> {
                    var campo = catalogo.campo(c.codigo());
                    String etiqueta = campo == null ? c.codigo() : campo.etiqueta();
                    String fecha = c.fechaEntrega() == null ? null : c.fechaEntrega().toString();
                    return new Pendiente(c.codigo(), etiqueta, c.responsable(), fecha);
                })
                .toList();

        var cuerpo = Map.of(
                "codigo", solicitud.codigo(),
                "titulo", solicitud.titulo(),
                "tipoIngreso", solicitud.tipoIngreso(),
                "proyecto", solicitud.proyecto(),
                "datosSdi", datos,
                "fragmentos", List.of(),
                "camposPendientes", pendientes);

        SeccionGeneradaDTO respuesta = cliente.post().uri("/llm/redactar-seccion")
                .contentType(MediaType.APPLICATION_JSON)
                .body(cuerpo)
                .retrieve()
                .body(SeccionGeneradaDTO.class);

        if (respuesta == null || respuesta.metadatos() == null) {
            throw new IllegalStateException("El Asistente devolvió una sección incompleta.");
        }
        return respuesta;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record VersionRespuesta(String version) {}

    private record Pendiente(String codigo, String etiqueta, String responsable,
                             String fechaEntrega) {}
}

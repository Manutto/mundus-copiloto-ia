package com.mundusTest.pptest.service.Busqueda;

import com.mundusTest.pptest.repository.Busqueda.BusquedaSemanticaRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;
import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import java.util.List;
import java.util.Map;
import java.util.HashMap;

@Service
public class BusquedaSemanticaService {

    private final BusquedaSemanticaRepository repository;
    private final RestTemplate restTemplate;
    
    @Value("${python.embedding.api.url:http://localhost:8000/vectorizar}")
    private String pythonApiUrl;

    public BusquedaSemanticaService(BusquedaSemanticaRepository repository) {
        this.repository = repository;
        this.restTemplate = new RestTemplate(); 
    }

    public List<Map<String, Object>> buscar(String preguntaUsuario, int limite) {
        String vectorPregunta = generarVectorDesdeTexto(preguntaUsuario);
        return repository.buscarFragmentosSimilares(vectorPregunta, limite);
    }

    private String generarVectorDesdeTexto(String texto) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        
        Map<String, String> requestBody = new HashMap<>();
        requestBody.put("texto", "query: " + texto);
        
        HttpEntity<Map<String, String>> request = new HttpEntity<>(requestBody, headers);
        
        ResponseEntity<String> response = restTemplate.postForEntity(pythonApiUrl, request, String.class);
        
        if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
            return response.getBody();
        } else {
            throw new RuntimeException("Error al generar el vector en el servicio de Python");
        }
    }
}
package com.mundusTest.pptest.service.ddp;

import com.mundusTest.pptest.service.guias.SeaPdfTextoExtractor;
import com.mundusTest.pptest.service.integracion.PreparadorLocalService;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Service
public class DdpPreparador {
  public record Resultado(int secciones_detectadas, int secciones_indice, int paginas_sin_texto,
      int paginas_ocr, List<Map<String, Object>> fragmentos) {}

  private final SeaPdfTextoExtractor extractor;
  private final JsonMapper json;
  private final PreparadorLocalService preparador;
  private final Path catalogo;

  public DdpPreparador(SeaPdfTextoExtractor extractor, JsonMapper json, PreparadorLocalService preparador,
      @Value("${sea.ddp.catalogo:}") String catalogo) {
    this.extractor = extractor;
    this.json = json;
    this.preparador = preparador;
    this.catalogo = catalogo.isBlank() ? null : Path.of(catalogo);
  }

  public Resultado preparar(Map<String, Object> ficha, byte[] pdf)
      throws IOException {
    var paginas = extractor.extraer(pdf).paginas().stream()
        .map(p -> (String) p.get("texto")).toList();
    var resultado = preparador.seccionarDdp(pdf,
        Map.of("ficha", ficha, "paginas", paginas, "catalogo", leerCatalogo()));
    return json.convertValue(resultado, Resultado.class);
  }

  private List<?> leerCatalogo() throws IOException {
    try (var archivo = catalogo == null
        ? new ClassPathResource("sdi/estructura_ddp.json").getInputStream()
        : Files.newInputStream(catalogo)) {
      Object contenido = json.readValue(archivo, new TypeReference<Object>() {});
      if (contenido instanceof Map<?, ?> mapa) contenido = mapa.get("secciones");
      if (contenido instanceof List<?> secciones && !secciones.isEmpty()) return secciones;
      throw new IOException("estructura_ddp.json debe contener la lista de secciones de C1.");
    }
  }
}

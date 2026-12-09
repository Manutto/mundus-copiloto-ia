package com.mundusTest.pptest.service.ddp;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

@Service
public class DdpPaquete {
  private final JsonMapper json;
  private final Path salida;

  public DdpPaquete(JsonMapper json, @Value("${sea.ddp.salida:../output/ddp}") String salida) {
    this.json = json;
    this.salida = Path.of(salida);
  }

  public Path escribir(String tipologia, List<Map<String, Object>> fuentes,
      List<Map<String, Object>> fragmentos, List<Map<String, Object>> excluidos) throws IOException {
    Path dia = Files.createDirectories(salida.resolve(LocalDate.now().toString()));
    Path lote = Files.createTempDirectory(dia, "ddp-" + tipologia + "-");
    var archivos = new TreeMap<String, Map<String, Object>>();
    archivos.put("documentos.jsonl", escribirFilas(lote, "documentos.jsonl", fuentes));
    archivos.put("fragmentos.jsonl", escribirFilas(lote, "fragmentos.jsonl", fragmentos));
    archivos.put("excluidos.jsonl", escribirFilas(lote, "excluidos.jsonl", excluidos));
    // El manifiesto se escribe al final y el hash usa el mismo orden que paquete_datos.py.
    json.writeValue(lote.resolve("manifest.json").toFile(),
        Map.of("schema_version", "mundus-paquete-datos-v1", "llm_conectada", false,
            "validado_para_llm", false, "embeddings_generados", false, "archivos", archivos,
            "paquete_id", sha(json.writeValueAsBytes(archivos))));
    return lote.toAbsolutePath().normalize();
  }

  private Map<String, Object> escribirFilas(Path lote, String nombre, List<Map<String, Object>> filas)
      throws IOException {
    Path archivo = lote.resolve(nombre);
    try (var escritor = Files.newBufferedWriter(archivo, StandardCharsets.UTF_8)) {
      for (var fila : filas) {
        escritor.write(json.writeValueAsString(fila));
        escritor.write('\n');
      }
    }
    return new TreeMap<>(Map.of("bytes", Files.size(archivo), "registros", filas.size(),
        "sha256", sha(Files.readAllBytes(archivo))));
  }

  static String sha(byte[] bytes) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    } catch (NoSuchAlgorithmException error) {
      throw new IllegalStateException(error);
    }
  }
}

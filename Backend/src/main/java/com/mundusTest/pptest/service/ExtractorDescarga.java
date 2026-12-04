package com.mundusTest.pptest.service;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/** Descarga acotada para los endpoints históricos del extractor. */
@Service
public class ExtractorDescarga {
  private final Set<String> hosts;
  private final int maxBytes;

  public ExtractorDescarga(
      @Value("${extractor.allowed-hosts:sea.gob.cl,www.sea.gob.cl}") String allowedHosts,
      @Value("${extractor.max-bytes:52428800}") int maxBytes) {
    this.hosts =
        Arrays.stream(allowedHosts.split(","))
            .map(String::strip)
            .map(s -> s.toLowerCase(Locale.ROOT))
            .filter(s -> !s.isEmpty())
            .collect(Collectors.toUnmodifiableSet());
    if (maxBytes < 1024 || maxBytes > 104857600) {
      throw new IllegalArgumentException("extractor.max-bytes debe estar entre 1024 y 104857600.");
    }
    this.maxBytes = maxBytes;
  }

  URI validar(String input) throws IOException {
    try {
      URI uri = URI.create(input.strip());
      if (!"https".equalsIgnoreCase(uri.getScheme())
          || uri.getHost() == null
          || !hosts.contains(uri.getHost().toLowerCase(Locale.ROOT))
          || uri.getUserInfo() != null
          || (uri.getPort() != -1 && uri.getPort() != 443)) {
        throw new IOException("Usa una URL HTTPS de un dominio permitido para el extractor.");
      }
      // Los fragmentos del visor (#page=N) no forman parte de la descarga.
      String url = uri.toASCIIString();
      int fragmento = url.indexOf('#');
      return URI.create(fragmento < 0 ? url : url.substring(0, fragmento));
    } catch (IllegalArgumentException | NullPointerException ex) {
      throw new IOException("URL inválida.", ex);
    }
  }

  public byte[] descargar(String input) throws IOException {
    URI uri = validar(input);
    for (int intento = 0; intento < 5; intento++) {
      HttpURLConnection connection = (HttpURLConnection) uri.toURL().openConnection();
      connection.setInstanceFollowRedirects(false);
      connection.setConnectTimeout(15000);
      connection.setReadTimeout(30000);
      connection.setRequestProperty("User-Agent", "MundusSEA-Extractor/1.0");
      try {
        int code = connection.getResponseCode();
        if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
          String location = connection.getHeaderField("Location");
          if (location == null) throw new IOException("Redirección sin destino.");
          uri = validar(uri.resolve(location).toString());
          continue;
        }
        if (code != 200) throw new IOException("El servidor respondió HTTP " + code);
        if (connection.getContentLengthLong() > maxBytes)
          throw new IOException("Archivo demasiado grande.");
        try (InputStream body = connection.getInputStream()) {
          byte[] bytes = body.readNBytes(maxBytes + 1);
          if (bytes.length > maxBytes) throw new IOException("Archivo demasiado grande.");
          return bytes;
        }
      } finally {
        connection.disconnect();
      }
    }
    throw new IOException("Demasiadas redirecciones.");
  }
}

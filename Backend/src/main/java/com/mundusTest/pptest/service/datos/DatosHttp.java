package com.mundusTest.pptest.service.datos;

import com.mundusTest.pptest.dto.DocumentoDescargadoDTO;
import com.mundusTest.pptest.repository.datos.DatosRepositorio;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.util.Locale;
import java.util.Set;
import org.springframework.stereotype.Component;

/** Solo fuentes públicas oficiales; valida cada redirección, bytes y tiempo de lectura. */
@Component
public class DatosHttp {
  private final DatosRepositorio repo;

  public DatosHttp(DatosRepositorio repo) {
    this.repo = repo;
  }

  private static final Set<String> HOSTS =
      Set.of(
          "sea.gob.cl",
          "www.sea.gob.cl",
          "seia.sea.gob.cl",
          "firma.sea.gob.cl",
          "infofirma.sea.gob.cl",
          "recursos.sea.gob.cl",
          "snifa.sma.gob.cl");

  public static URI validar(String input) throws IOException {
    try {
      URI uri = URI.create(input.strip());
      String scheme = uri.getScheme();
      if (uri.getHost() == null
          || !HOSTS.contains(uri.getHost().toLowerCase(Locale.ROOT))
          || uri.getUserInfo() != null
          || (uri.getPort() != -1 && uri.getPort() != 443)
          || !("https".equalsIgnoreCase(scheme) || "http".equalsIgnoreCase(scheme))) {
        throw new IOException("URL fuera de las fuentes oficiales permitidas.");
      }
      String url = uri.toASCIIString().replaceFirst("(?i)^http:", "https:");
      int fragment = url.indexOf('#');
      return URI.create(fragment < 0 ? url : url.substring(0, fragment));
    } catch (IllegalArgumentException | NullPointerException e) {
      throw new IOException("URL oficial inválida.", e);
    }
  }

  public DocumentoDescargadoDTO descargar(String input) throws IOException {
    URI uri = validar(input);
    for (int redirect = 0; redirect < 6; redirect++) {
      var waits = repo.esperaFuente(uri.getHost());
      if (!waits.isEmpty())
        throw new FuenteLimitada(
            uri.getHost(), ((java.sql.Timestamp) waits.get(0).get("reintentar_desde")).toInstant());
      HttpURLConnection c = (HttpURLConnection) uri.toURL().openConnection();
      c.setConnectTimeout(15000);
      c.setReadTimeout(30000);
      c.setInstanceFollowRedirects(false);
      c.setRequestProperty("User-Agent", "Mundus-Datos-Piloto/1.0");
      c.setRequestProperty("Accept", "text/html,application/pdf,application/octet-stream;q=0.8");
      try {
        int status = c.getResponseCode();
        if (Set.of(301, 302, 303, 307, 308).contains(status)) {
          String location = c.getHeaderField("Location");
          if (location == null) throw new IOException("Redirección sin destino.");
          uri = validar(uri.resolve(location).toString());
          continue;
        }
        if (status == 429) {
          java.time.Instant until =
              reintento(c.getHeaderField("Retry-After"), java.time.Instant.now());
          repo.registrarEsperaFuente(uri.getHost(), java.sql.Timestamp.from(until));
          throw new FuenteLimitada(uri.getHost(), until);
        }
        if (status != 200) throw new IOException("Fuente oficial respondió HTTP " + status);
        int limit = 50 * 1024 * 1024;
        if (c.getContentLengthLong() > limit) throw new IOException("Documento mayor a 50 MiB.");
        long start = System.nanoTime();
        try (var in = c.getInputStream();
            var out = new ByteArrayOutputStream()) {
          byte[] buffer = new byte[16384];
          int n;
          while ((n = in.read(buffer)) != -1) {
            if (out.size() + n > limit) throw new IOException("Documento mayor a 50 MiB.");
            if ((System.nanoTime() - start) / 1_000_000_000L > 120)
              throw new IOException("Tiempo total de descarga agotado.");
            out.write(buffer, 0, n);
          }
          return new DocumentoDescargadoDTO(
              uri.toString(),
              c.getContentType() == null ? "application/octet-stream" : c.getContentType(),
              out.toByteArray());
        }
      } finally {
        c.disconnect();
      }
    }
    throw new IOException("Demasiadas redirecciones.");
  }

  public static java.time.Instant reintento(String value, java.time.Instant now) {
    if (value != null)
      try {
        long seconds = Long.parseLong(value.strip());
        return now.plusSeconds(Math.max(1, seconds));
      } catch (Exception ignored) {
        try {
          var date =
              java.time.ZonedDateTime.parse(
                      value, java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME)
                  .toInstant();
          if (date.isAfter(now)) return date;
        } catch (Exception ignoredDate) {
        }
      }
    return now.plusSeconds(300);
  }

  public static class FuenteLimitada extends IOException {
    public final String host;
    public final java.time.Instant hasta;

    public FuenteLimitada(String host, java.time.Instant hasta) {
      super("HTTP 429: fuente " + host + " en espera hasta " + hasta);
      this.host = host;
      this.hasta = hasta;
    }
  }
}

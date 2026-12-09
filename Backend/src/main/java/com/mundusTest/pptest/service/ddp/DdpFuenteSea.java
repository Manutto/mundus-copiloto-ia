package com.mundusTest.pptest.service.ddp;

import com.mundusTest.pptest.service.ProyectoSeiaService.CandidatoDdp;
import com.mundusTest.pptest.service.datos.DatosHttp;
import com.mundusTest.pptest.support.datos.ExpedienteParser;
import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.stereotype.Service;

@Service
public class DdpFuenteSea {
  private static final String EXPEDIENTE =
      "https://seia.sea.gob.cl/expediente/xhr_expediente2.php?id_expediente=";
  private static final Pattern TITULO = Pattern.compile(
      "^(?:[0-9]+ )?(?:cap(?:itulo)?[. ]*0?\\d+[ .:-]+)?"
          + "(?:descripcion (?:del? )?(?:proyecto|actividad)\\b|ddp\\b).*");
  private static final Pattern FECHA = Pattern.compile(
      "fecha de ingreso al sistema electronico ?(?:: ?)?(\\d{1,2}) de (\\w+) de (\\d{4})");
  private static final List<String> MESES = List.of("enero", "febrero", "marzo", "abril", "mayo",
      "junio", "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre");

  public record Capitulo(String titulo, String url, LocalDate fecha, ByteArrayResource contenido) {
    public Capitulo(String titulo, String url, LocalDate fecha, byte[] pdf) {
      this(titulo, url, fecha, new ByteArrayResource(pdf));
    }

    public byte[] pdf() {
      return contenido.getByteArray();
    }
  }

  private final DatosHttp descarga;
  private final ExpedienteParser parser;

  public DdpFuenteSea(DatosHttp descarga, ExpedienteParser parser) {
    this.descarga = descarga;
    this.parser = parser;
  }

  public Capitulo descargar(CandidatoDdp proyecto, LocalDate desde)
      throws IOException {
    if (!proyecto.expediente().matches("[0-9]{1,15}"))
      throw new IOException("Identificador de expediente inválido.");
    var expediente = descarga.descargar(EXPEDIENTE + proyecto.expediente()).html();
    String forma = proyecto.ingreso().equals("DIA")
        ? "declaracion de impacto ambiental" : "estudio de impacto ambiental";
    String inicial = parser.enlaces(expediente).stream()
        .filter(a -> normalizar(a.titulo()).equals(forma)
            || normalizar(a.titulo()).equals(forma + " (" + proyecto.ingreso().toLowerCase(Locale.ROOT) + ")"))
        .map(ExpedienteParser.Enlace::url).findFirst()
        .orElseThrow(() -> new IOException("El expediente no enlaza la presentación inicial."));
    var presentacion = descarga.descargar(inicial).html();
    var fecha = FECHA.matcher(normalizar(presentacion.text()));
    if (!fecha.find() || !MESES.contains(fecha.group(2)))
      throw new IOException("No se encontró la fecha de ingreso en la presentación.");
    LocalDate ingreso = LocalDate.of(Integer.parseInt(fecha.group(3)),
        MESES.indexOf(fecha.group(2)) + 1, Integer.parseInt(fecha.group(1)));
    if (ingreso.isBefore(desde)) throw new IOException("Ingreso anterior al período solicitado.");
    var enlace = parser.enlaces(presentacion).stream()
        .filter(a -> TITULO.matcher(normalizar(a.titulo())).matches())
        .filter(a -> a.url().toLowerCase(Locale.ROOT).matches(".*\\.pdf(?:[?#].*)?"))
        .findFirst().orElseThrow(() -> new IOException("La presentación no enlaza una DdP en PDF."));
    var documento = descarga.descargar(enlace.url());
    if (!documento.pdf()) throw new IOException("El capítulo descargado no es un PDF.");
    return new Capitulo(enlace.titulo(), documento.url(), ingreso, documento.bytes());
  }

  static String normalizar(String texto) {
    return ExpedienteParser.normalizar(texto).replaceAll("\\s+", " ").strip();
  }
}

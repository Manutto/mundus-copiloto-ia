package com.mundusTest.pptest.service.ddp;

import com.mundusTest.pptest.repository.ddp.DdpRepositorio;
import com.mundusTest.pptest.repository.ddp.DdpRepositorio.Documento;
import com.mundusTest.pptest.repository.ddp.DdpRepositorio.Fragmento;
import com.mundusTest.pptest.service.ProyectoSeiaService;
import com.mundusTest.pptest.service.datos.DatosHttp.FuenteLimitada;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

@Service
public class DdpService {
  private final ProyectoSeiaService proyectos;
  private final DdpFuenteSea sea;
  private final DdpPreparador preparador;
  private final DdpRepositorio repo;
  private final DdpPaquete paquete;
  private final JsonMapper json;
  private final AtomicBoolean sincronizando = new AtomicBoolean();

  public DdpService(ProyectoSeiaService proyectos, DdpFuenteSea sea, DdpPreparador preparador,
      DdpRepositorio repo, DdpPaquete paquete, JsonMapper json) {
    this.proyectos = proyectos;
    this.sea = sea;
    this.preparador = preparador;
    this.repo = repo;
    this.paquete = paquete;
    this.json = json;
  }

  public List<Map<String, Object>> listar(String tipologia) {
    return repo.listar(tipologia(tipologia));
  }

  public Map<String, Object> sincronizar(String filtro, int anios, int limite) {
    String tipologia = tipologia(filtro);
    if (anios < 1 || anios > 2 || limite < 1 || limite > 10)
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Usa 1 a 2 años y un límite de 1 a 10.");
    if (!sincronizando.compareAndSet(false, true))
      throw new ResponseStatusException(HttpStatus.CONFLICT, "Ya hay una sincronización de DdP en curso.");
    try {
      return ejecutar(tipologia, anios, limite);
    } catch (IOException error) {
      throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "No se pudo exportar el lote DdP.", error);
    } finally {
      sincronizando.set(false);
    }
  }

  private Map<String, Object> ejecutar(String tipologia, int anios, int limite)
      throws IOException {
    LocalDate desde = LocalDate.now(ZoneId.of("America/Santiago")).minusYears(anios);
    var fuentes = new ArrayList<Map<String, Object>>();
    var fragmentos = new ArrayList<Map<String, Object>>();
    var excluidos = new ArrayList<Map<String, Object>>();
    var incidencias = new ArrayList<Map<String, String>>();
    var evaluados = new HashSet<String>();
    for (var proyecto : proyectos.candidatosDdp(tipologia, desde, 25)) {
      if (fuentes.size() == limite) break;
      if (!evaluados.add(proyecto.expediente())) continue;
      try {
        var capitulo = sea.descargar(proyecto, desde);
        String sha = DdpPaquete.sha(capitulo.pdf());
        String fuenteId = "proyecto:" + proyecto.expediente() + ":ddp:" + sha;
        var ficha = Map.<String, Object>of("expediente", proyecto.expediente(),
            "nombre", proyecto.nombre(), "forma_presentacion", proyecto.ingreso(),
            "tipologia_seia", tipologia, "titulo_capitulo", capitulo.titulo(),
            "sha256", sha, "pdf", capitulo.url());
        var resultado = preparador.preparar(ficha, capitulo.pdf());
        if (resultado.fragmentos().isEmpty()
            || 100L * resultado.secciones_detectadas() < 80L * resultado.secciones_indice())
          throw new IOException("Cobertura de índice inferior al 80 %. Requiere revisión.");
        var fuente = Map.<String, Object>of("fuente_id", fuenteId, "expediente_id", proyecto.expediente(),
            "fuente", Map.of("titulo", proyecto.nombre(), "tipo", "DDP", "url", capitulo.url(),
                "sha256", sha, "tipologia", tipologia, "forma_presentacion", proyecto.ingreso(),
                "fecha_ingreso", capitulo.fecha().toString(), "estado", proyecto.estado()));
        var filas = new ArrayList<Fragmento>();
        for (var fila : resultado.fragmentos()) {
          var meta = (Map<?, ?>) fila.get("metadatos");
          String texto = (String) fila.get("texto");
          var alertas = (List<?>) fila.get("alertas");
          boolean excluido = alertas.contains("OCR_BAJA_CONFIANZA") || alertas.contains("OCR_NO_COMPLETADO")
              || texto.indexOf('\uFFFD') >= 0;
          if (!fuenteId.equals(fila.get("fuente_id")) ||
              !DdpPaquete.sha(texto.getBytes(StandardCharsets.UTF_8)).equals(fila.get("sha256_texto")))
            throw new IOException("Fragmento sin origen o huella verificable.");
          if (excluido) fila.put("motivo_exclusion", "EXTRACCION_REQUIERE_REVISION");
          filas.add(new Fragmento((String) fila.get("id"), (String) meta.get("seccion_ddp"),
              ((Number) meta.get("pagina_pdf")).intValue(), texto, json.writeValueAsString(fila),
              excluido));
        }
        repo.guardar(new Documento(proyecto.expediente(), proyecto.nombre(), tipologia,
            proyecto.ingreso(), capitulo.fecha(), proyecto.estado(), capitulo.url(), sha, capitulo.pdf(),
            resultado.secciones_indice(), resultado.secciones_detectadas(), json.writeValueAsString(fuente)), filas);
        fuentes.add(fuente);
        for (int i = 0; i < filas.size(); i++)
          (filas.get(i).excluido() ? excluidos : fragmentos).add(resultado.fragmentos().get(i));
      } catch (FuenteLimitada error) {
        incidencias.add(Map.of("expediente", proyecto.expediente(), "motivo", error.getMessage()));
        break;
      } catch (IOException error) {
        if (Thread.currentThread().isInterrupted())
          throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Sincronización interrumpida.", error);
        incidencias.add(Map.of("expediente", proyecto.expediente(), "motivo", error.getMessage()));
      }
    }
    String ruta = fuentes.isEmpty() ? "" : paquete.escribir(tipologia, fuentes, fragmentos, excluidos).toString();
    return Map.of("tipologia", tipologia, "desde", desde.toString(), "documentos", fuentes.size(),
        "fragmentos", fragmentos.size(), "excluidos", excluidos.size(), "incidencias", incidencias,
        "paquete", ruta);
  }

  static String tipologia(String valor) {
    String codigo = valor.strip().toLowerCase(Locale.ROOT);
    if (codigo.equals("b") || codigo.equals("b.")) return "b.1";
    if (codigo.matches("[a-zñ]")) return codigo + ".";
    if (codigo.matches("[a-zñ]\\.(?:[0-9]{1,2})?")) return codigo;
    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tipología SEA inválida.");
  }
}

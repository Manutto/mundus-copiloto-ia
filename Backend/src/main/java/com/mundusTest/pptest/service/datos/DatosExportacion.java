package com.mundusTest.pptest.service.datos;

import com.mundusTest.pptest.repository.datos.DatosRepositorio;
import com.mundusTest.pptest.support.datos.DatosFragmentos;
import com.mundusTest.pptest.support.datos.DatosIntegridad;
import java.time.Instant;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class DatosExportacion {
  private final DatosRepositorio repo;
  private final DatosMatrizService matrices;

  public DatosExportacion(DatosRepositorio repo, DatosMatrizService matrices) {
    this.repo = repo;
    this.matrices = matrices;
  }

  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  @SuppressWarnings("unchecked")
  public Map<String, Object> proyecto(String id) {
    var project = repo.fichaCompleta(id);
    if (project.isEmpty())
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Expediente no incorporado");
    Map<String, Object> result = new LinkedHashMap<>();
    result.put("schema_version", "mundus-expediente-v1");
    result.put("exportado_en", Instant.now().toString());
    result.put("proyecto", project.get(0));
    result.put("versiones_ficha_geografica", repo.versionesFicha(id));
    result.put(
        "documentos",
        repo.documentos(id).stream()
            .filter(d -> !"EXCLUIDO_NAVEGACION".equals(d.get("estado")))
            .toList());
    result.put("exclusiones", repo.documentosExcluidos(id));
    result.put("versiones_documentos", repo.versionesExportables(id));
    result.put("preparaciones_pdf", repo.preparacionesExportables(id));
    result.put("evidencias_pas", repo.permisos(id));
    Map<String, Map<String, String>> texts = new HashMap<>();
    for (var prep : (List<Map<String, Object>>) result.get("preparaciones_pdf")) {
      Map<String, Object> extracted = (Map<String, Object>) prep.get("resultado");
      if (!Objects.equals(prep.get("sha256_original"), extracted.get("sha256_pdf")))
        throw new IllegalStateException("Hash de preparación inconsistente");
      texts.put(String.valueOf(prep.get("id")), DatosIntegridad.verificar(extracted));
    }
    Map<String, String> htmlTexts = new HashMap<>();
    List<Map<String, Object>> htmlChunks = new ArrayList<>();
    for (var v : (List<Map<String, Object>>) result.get("versiones_documentos"))
      if (v.get("texto") instanceof String text) {
        htmlTexts.put(String.valueOf(v.get("id")), text);
        htmlChunks.addAll(DatosFragmentos.html(v.get("id"), text));
      }
    result.put("fragmentos_html", htmlChunks);
    for (var e : (List<Map<String, Object>>) result.get("evidencias_pas")) {
      String block = (String) e.get("bloque_id"), source;
      if (block.equals("html.texto")) source = htmlTexts.get(String.valueOf(e.get("version_id")));
      else {
        String[] parts = block.split(":", 3);
        if (parts.length != 3 || !texts.containsKey(parts[1]))
          throw new IllegalStateException("Evidencia sin preparación de origen");
        source = texts.get(parts[1]).get(parts[2]);
      }
      DatosIntegridad.verificarCita(
          source,
          ((Number) e.get("offset_inicio")).intValue(),
          ((Number) e.get("offset_fin")).intValue(),
          (String) e.get("cita"),
          (String) e.get("sha256_cita"));
    }
    result.put(
        "integridad",
        Map.of("hashes_fragmentos_y_citas", "VERIFICADOS", "validacion_semantica", false));
    result.put(
        "reglas_evidencia",
        Map.of(
            "estado_permiso",
            "NO_DETERMINADO: la detección es una mención, no un otorgamiento ni prueba de"
                + " aplicabilidad.",
            "offset_unidad",
            "UTF-16, fin exclusivo",
            "bloque_pdf",
            "prep:<preparacion_id>:<bloque_id>; offsets sobre resultado.paginas[].bloques[].texto",
            "bloque_html",
            "html.texto; offsets sobre versiones_documentos[].texto; pagina=0 (sin paginación PDF)",
            "reglamento",
            "Solo se identifica si se nombra en el contexto literal; no se asume por número de"
                + " artículo.",
            "snifa",
            "La coincidencia de establecimiento debe validarse; revisar relacion_expediente en"
                + " metadatos."));
    result.put(
        "calidad",
        Map.of(
            "validado_para_llm",
            false,
            "validacion_humana",
            false,
            "expediente_completo",
            false,
            "pendientes",
            repo.estadosDocumentos(id),
            "motivos",
            List.of(
                "Pilotaje acotado por cantidad y rango de páginas",
                "Tablas, fórmulas, OCR, mapas y aplicabilidad de permisos requieren revisión",
                "Enlaces observados no garantizan todos los antecedentes oficiales",
                "La ubicación es un punto de referencia, no la huella del proyecto")));
    result.put("llm_conectada", false);
    result.put("embeddings_generados", false);
    try {
      result.put("matriz_permisos", matrices.obtener(id));
    } catch (ResponseStatusException ex) {
      if (ex.getStatusCode().value() != 404) throw ex;
      result.put("matriz_permisos", null);
    }
    return result;
  }
}

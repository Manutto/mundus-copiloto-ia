package com.mundusTest.pptest.service.datos;

import com.mundusTest.pptest.dto.DocumentoDescargadoDTO;
import com.mundusTest.pptest.repository.datos.DatosRepositorio;
import com.mundusTest.pptest.service.integracion.PreparadorLocalService;
import com.mundusTest.pptest.support.datos.DatosCoberturaPdf;
import com.mundusTest.pptest.support.datos.PermisoExtractor;
import java.util.*;
import org.apache.pdfbox.io.MemoryUsageSetting;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.springframework.stereotype.Service;

@Service
public class DatosPreparacionService {
  public static final String ALGORITMO = "pdf-estructura-v4-pdfplumber-0.11.9-tesseract5";
  private final DatosRepositorio repo;
  private final PreparadorLocalService client;
  private final PermisoExtractor permisos;

  public DatosPreparacionService(
      DatosRepositorio repo, PreparadorLocalService client, PermisoExtractor permisos) {
    this.repo = repo;
    this.client = client;
    this.permisos = permisos;
  }

  public Map<String, Object> guia(String tipo, int id, int desde, int hasta, boolean ocr)
      throws Exception {
    var row = repo.originalGuia(tipo, id);
    return preparar(
        "CATALOGO",
        ((Number) row.get("id")).longValue(),
        (byte[]) row.get("pdf_original"),
        desde,
        hasta,
        ocr);
  }

  public Map<String, Object> documento(long id, int desde, int hasta, boolean ocr)
      throws Exception {
    var row = repo.originalDocumento(id);
    byte[] pdf = (byte[]) row.get("contenido");
    if (!new DocumentoDescargadoDTO("", "", pdf).pdf())
      throw new IllegalArgumentException(
          "El original no es un PDF. Consulta su formato y estructura HTML.");
    return preparar("EXPEDIENTE", ((Number) row.get("id")).longValue(), pdf, desde, hasta, ocr);
  }

  @SuppressWarnings("unchecked")
  public Map<String, Object> preparar(
      String type, long version, byte[] pdf, int desde, int hasta, boolean ocr) throws Exception {
    if (desde < 1 || hasta < desde || hasta - desde >= 100 || hasta > 5000)
      throw new IllegalArgumentException(
          "Selecciona entre 1 y 100 páginas por tarea, hasta la página 5000.");
    Map<String, Object> params = new TreeMap<>(Map.of("desde", desde, "hasta", hasta, "ocr", ocr));
    Map<String, Object> cached = repo.cache(type, String.valueOf(version), params, ALGORITMO);
    if (cached != null) return cached;
    Map<String, Object> result = client.extraer(pdf, desde, hasta, ocr);
    Map<String, Object> saved =
        repo.guardarPreparacion(type, String.valueOf(version), pdf, params, result);
    Map<String, Object> response = new LinkedHashMap<>(saved);
    response.put("cobertura_completa", result.get("cobertura_completa"));
    response.put("con_alertas", true);
    return response;
  }

  public void mencionesHtml(long version, String text) {
    for (var m : permisos.extraer(text))
      repo.evidencia(version, 0, "html.texto", m, "MENCION_HTML");
  }

  public Map<String, Object> completo(long document, long task, DatosTareas tasks)
      throws Exception {
    var row = repo.originalDocumento(document);
    long version = ((Number) row.get("id")).longValue();
    byte[] bytes = (byte[]) row.get("contenido");
    int pages;
    if (!new DocumentoDescargadoDTO("", "", bytes).pdf())
      throw new IllegalArgumentException("El original no es PDF");
    try (var pdf =
        PDDocument.load(
            new java.io.ByteArrayInputStream(bytes), MemoryUsageSetting.setupTempFileOnly())) {
      pages = pdf.getNumberOfPages();
    }
    var ranges = repo.rangosPreparados(String.valueOf(version), ALGORITMO);
    // Diez páginas mantienen los lotes escaneados dentro del tiempo de OCR del servicio.
    List<int[]> missing = DatosCoberturaPdf.faltantes(pages, ranges, 10);
    List<Map<String, Object>> results = new ArrayList<>();
    for (int[] range : missing) {
      tasks.avance(
          task,
          "Documento " + document + ": páginas " + range[0] + "–" + range[1] + " de " + pages);
      results.add(preparar("EXPEDIENTE", version, bytes, range[0], range[1], true));
    }
    return Map.of(
        "documento_id",
        document,
        "version_id",
        version,
        "total_paginas_pdf",
        pages,
        "rangos_nuevos",
        results,
        "cobertura_paginas_completa",
        true,
        "validacion_humana",
        false,
        "con_alertas",
        true);
  }
}

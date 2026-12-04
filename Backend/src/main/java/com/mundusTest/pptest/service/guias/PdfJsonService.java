package com.mundusTest.pptest.service.guias;

import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/** Contrato común para PDF locales y remotos, sin inventar estructura del documento. */
@Service
public class PdfJsonService {
  private final SeaPdfTextoExtractor extractor;

  public PdfJsonService(SeaPdfTextoExtractor extractor) {
    this.extractor = extractor;
  }

  public Map<String, Object> convertir(byte[] bytes, String nombre) throws IOException {
    var resultado = extractor.extraer(bytes);
    List<Map<String, Object>> paginas = new ArrayList<>();
    for (var pagina : resultado.paginas()) {
      String original = (String) pagina.get("texto");
      String texto = SeaTextoPreparador.limpiar(original);
      Map<String, Object> salida = new LinkedHashMap<>();
      salida.put("pagina", pagina.get("pagina"));
      salida.put("texto_original", original);
      salida.put("texto", texto);
      salida.put("caracteres", texto.length());
      salida.put("alertas", SeaTextoPreparador.alertas(texto));
      paginas.add(salida);
    }
    Map<String, Object> json = new LinkedHashMap<>();
    json.put("status", "success");
    json.put("schema_version", "mundus-pdf-json-v2");
    json.put("metadatos_extraccion", SeaPdfTextoExtractor.metadatos());
    json.put("nombre_archivo", nombre);
    json.put("sha256_pdf", hash(bytes));
    json.put("total_paginas", resultado.numeroPaginas());
    json.put("paginas_sin_texto", resultado.paginasSinTexto());
    json.put("ocr_aplicado", false);
    json.put("estructura_visual_validada", false);
    json.put(
        "advertencias",
        List.of(
            "El texto conserva la numeración de páginas del PDF, no la impresa.",
            "La lectura de columnas, tablas, fórmulas, imágenes y mapas requiere validación"
                + " adicional.",
            "La ausencia de alertas de texto no certifica fidelidad visual ni aptitud para una"
                + " LLM."));
    json.put("data", paginas);
    return json;
  }

  private static String hash(byte[] bytes) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("SHA-256 no disponible", e);
    }
  }
}

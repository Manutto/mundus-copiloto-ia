package com.mundusTest.pptest.controller;

import com.mundusTest.pptest.service.ExtractorDescarga;
import com.mundusTest.pptest.service.guias.PdfJsonService;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.*;
import org.apache.poi.sl.usermodel.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/extractor")
public class PptExtractorController {
  private final ExtractorDescarga descarga;
  private final PdfJsonService pdfJson;

  public PptExtractorController(ExtractorDescarga descarga, PdfJsonService pdfJson) {
    this.descarga = descarga;
    this.pdfJson = pdfJson;
  }

  // ---------------------------------------------------------
  // ENDPOINT 4: Leer un PDF desde un LINK (URL)
  // ---------------------------------------------------------
  @PostMapping("/url-pdf-a-json")
  public Map<String, Object> extraerPdfDesdeUrl(@RequestParam("url") String urlStr) {
    if (urlStr == null || urlStr.isBlank()) return generarError("Envía una URL válida.");
    try {
      byte[] bytes = descarga.descargar(urlStr);
      String ruta = java.net.URI.create(urlStr).getPath();
      String nombre = ruta.substring(ruta.lastIndexOf('/') + 1);
      return pdfJson.convertir(bytes, nombre.isBlank() ? "documento_url.pdf" : nombre);
    } catch (Exception e) {
      return generarError("Error procesando el PDF desde la URL: " + e.getMessage());
    }
  }

  @PostMapping("/pdf-a-json")
  public Map<String, Object> extraerPdfComoJson(@RequestParam("archivo") MultipartFile archivo) {
    if (archivo.isEmpty()) return generarError("Envía un archivo válido.");
    try {
      return pdfJson.convertir(archivo.getBytes(), archivo.getOriginalFilename());
    } catch (Exception e) {
      return generarError("Error procesando el PDF: " + e.getMessage());
    }
  }

  // ---------------------------------------------------------
  // ENDPOINT 1: Subir el archivo desde el PC (el que ya tenías)
  // ---------------------------------------------------------
  @PostMapping("/ppt-a-json")
  public Map<String, Object> extraerPptComoJson(@RequestParam("archivo") MultipartFile archivo) {
    if (archivo.isEmpty()) {
      return generarError("Por favor, envía un archivo válido.");
    }
    try (InputStream is = archivo.getInputStream()) {
      return procesarPpt(is, archivo.getOriginalFilename());
    } catch (Exception e) {
      return generarError("Error procesando el archivo local: " + e.getMessage());
    }
  }

  // ---------------------------------------------------------
  // ENDPOINT 2: NUEVO - Leer el archivo desde un LINK (URL)
  // ---------------------------------------------------------
  @PostMapping("/url-a-json")
  public Map<String, Object> extraerPptDesdeUrl(@RequestParam("url") String urlStr) {
    if (urlStr == null || urlStr.trim().isEmpty()) {
      return generarError("Por favor, envía una URL válida.");
    }
    try {
      try (InputStream is = new ByteArrayInputStream(descarga.descargar(urlStr))) {
        // Intentamos sacar el nombre del archivo desde el link
        String nombreArchivo = urlStr.substring(urlStr.lastIndexOf('/') + 1);
        if (!nombreArchivo.contains(".")) nombreArchivo = "presentacion_desde_url.pptx";

        return procesarPpt(is, nombreArchivo);
      }
    } catch (Exception e) {
      return generarError("Error descargando o leyendo la URL: " + e.getMessage());
    }
  }

  // ---------------------------------------------------------
  // MOTOR CENTRAL: Hace la magia para ambos endpoints de PPT
  // ---------------------------------------------------------
  private Map<String, Object> procesarPpt(InputStream is, String nombreArchivo) throws Exception {
    Map<String, Object> respuestaJson = new LinkedHashMap<>();
    List<Map<String, Object>> listaDiapositivas = new ArrayList<>();

    try (SlideShow<?, ?> ppt = SlideShowFactory.create(is)) {
      int numeroDiapositiva = 1;

      for (Slide<?, ?> slide : ppt.getSlides()) {
        Map<String, Object> diapositivaJson = new LinkedHashMap<>();
        diapositivaJson.put("diapositiva", numeroDiapositiva);

        List<String> textosDeSlide = new ArrayList<>();
        List<List<String>> tablasDeSlide = new ArrayList<>();

        for (Shape<?, ?> shape : slide.getShapes()) {
          if (shape instanceof TextShape) {
            textosDeSlide.add(((TextShape<?, ?>) shape).getText());
          } else if (shape instanceof TableShape) {
            TableShape<?, ?> tabla = (TableShape<?, ?>) shape;
            int rows = tabla.getNumberOfRows();
            int cols = tabla.getNumberOfColumns();

            for (int r = 0; r < rows; r++) {
              List<String> filaJson = new ArrayList<>();
              for (int c = 0; c < cols; c++) {
                TableCell<?, ?> celda = tabla.getCell(r, c);
                filaJson.add(celda != null ? celda.getText() : "");
              }
              tablasDeSlide.add(filaJson);
            }
          }
        }

        diapositivaJson.put("textos", textosDeSlide);
        if (!tablasDeSlide.isEmpty()) {
          diapositivaJson.put("tablas", tablasDeSlide);
        }

        listaDiapositivas.add(diapositivaJson);
        numeroDiapositiva++;
      }

      respuestaJson.put("status", "success");
      respuestaJson.put("nombre_archivo", nombreArchivo);
      respuestaJson.put("total_diapositivas", numeroDiapositiva - 1);
      respuestaJson.put("data", listaDiapositivas);

      return respuestaJson;
    }
  }

  // ---------------------------------------------------------
  // UTILIDAD: Generador de Errores Estandarizado
  // ---------------------------------------------------------
  private Map<String, Object> generarError(String mensaje) {
    Map<String, Object> error = new LinkedHashMap<>();
    error.put("status", "error");
    error.put("mensaje", mensaje);
    return error;
  }
}

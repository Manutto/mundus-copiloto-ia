package com.mundusTest.pptest.dto.guias;

import java.util.List;
import java.util.Map;

/** Resultado de lectura compartido por extracción y persistencia del PDF. */
public record PdfTextoExtraidoDTO(
    int numeroPaginas, long caracteres, int paginasSinTexto, List<Map<String, Object>> paginas) {}

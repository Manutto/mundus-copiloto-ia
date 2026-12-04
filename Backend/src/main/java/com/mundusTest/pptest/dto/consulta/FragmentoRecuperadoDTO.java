package com.mundusTest.pptest.dto.consulta;

public record FragmentoRecuperadoDTO(
    Long fragmentoId,
    String documentoTipo,
    Long documentoId,
    String titulo,
    Integer pagina,
    String texto,
    Double similitud
) {}

package com.mundusTest.pptest.support.mundus;

import java.util.List;

/** 422: un texto del usuario coincide con un patrón de inyección de instrucciones (B04). */
public class EntradaRechazadaException extends SolicitudInvalidaException {
  private final String campo;
  private final String patron;

  public EntradaRechazadaException(String campo, String patron) {
    super(
        "El texto parece contener instrucciones dirigidas a un modelo de lenguaje y no se guardó.",
        List.of(error(campo, "texto rechazado por posible inyección de instrucciones (" + patron + ")")));
    this.campo = campo;
    this.patron = patron;
  }

  public String campo() {
    return campo;
  }

  public String patron() {
    return patron;
  }
}

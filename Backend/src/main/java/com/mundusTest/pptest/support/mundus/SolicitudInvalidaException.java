package com.mundusTest.pptest.support.mundus;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/**
 * Error 422 con cuerpo ProblemDetail y la lista "errores": [{campo, mensaje}]. Spring MVC lo
 * serializa sin necesidad de un @ControllerAdvice propio.
 */
public class SolicitudInvalidaException extends ErrorResponseException {
  public static final HttpStatusCode ESTADO = HttpStatusCode.valueOf(422);
  private final List<Map<String, String>> errores;

  public SolicitudInvalidaException(String detalle, List<Map<String, String>> errores) {
    super(ESTADO, problema(detalle, errores), null);
    this.errores = List.copyOf(errores);
  }

  public static Map<String, String> error(String campo, String mensaje) {
    Map<String, String> error = new LinkedHashMap<>();
    error.put("campo", campo);
    error.put("mensaje", mensaje);
    return error;
  }

  public List<Map<String, String>> errores() {
    return errores;
  }

  private static ProblemDetail problema(String detalle, List<Map<String, String>> errores) {
    ProblemDetail problema = ProblemDetail.forStatusAndDetail(ESTADO, detalle);
    problema.setTitle("Solicitud inválida");
    problema.setProperty("errores", List.copyOf(errores));
    return problema;
  }
}

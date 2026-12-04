package com.mundusTest.pptest.controller.mundus;

import com.mundusTest.pptest.service.mundus.CatalogoSdiService;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Catálogo SDI + estructura DdP (C1) para dibujar el formulario sin campos escritos a mano. */
@RestController
public class CatalogoSdiController {
  private final CatalogoSdiService service;

  public CatalogoSdiController(CatalogoSdiService service) {
    this.service = service;
  }

  @GetMapping("/api/mundus/sdi/catalogo")
  public Map<String, Object> catalogo() {
    return service.catalogoYEstructura();
  }
}

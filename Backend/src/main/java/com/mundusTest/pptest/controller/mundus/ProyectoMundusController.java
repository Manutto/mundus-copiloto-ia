package com.mundusTest.pptest.controller.mundus;

import com.mundusTest.pptest.dto.mundus.ProyectoResumenDTO;
import com.mundusTest.pptest.dto.mundus.CampoSdiDTO;
import com.mundusTest.pptest.dto.mundus.ProyectoSdiDTO;
import com.mundusTest.pptest.dto.mundus.VersionResumenDTO;
import com.mundusTest.pptest.service.mundus.ProyectoMundusService;
import com.mundusTest.pptest.support.mundus.ImportadorSdi;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Proyecto Mundus versionado (contrato C2, D14). Errores: 400, 404 y 422 en formato ProblemDetail. */
@RestController
@RequestMapping("/api/mundus/proyectos")
public class ProyectoMundusController {
  private final ProyectoMundusService service;
  private final ImportadorSdi importador;

  public ProyectoMundusController(ProyectoMundusService service, ImportadorSdi importador) {
    this.service = service;
    this.importador = importador;
  }

  @PostMapping(path = "/importar-sdi", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  public List<CampoSdiDTO> importar(@RequestParam("archivo") MultipartFile archivo) {
    return importador.leer(archivo);
  }

  @PostMapping
  public ResponseEntity<ProyectoSdiDTO> crear(@Valid @RequestBody ProyectoSdiDTO proyecto) {
    ProyectoSdiDTO creado = service.crear(proyecto);
    return ResponseEntity.created(URI.create("/api/mundus/proyectos/" + creado.proyectoId()))
        .body(creado);
  }

  @PutMapping("/{id}")
  public ProyectoSdiDTO editar(@PathVariable long id, @Valid @RequestBody ProyectoSdiDTO proyecto) {
    return service.editar(id, proyecto);
  }

  @GetMapping
  public List<ProyectoResumenDTO> listar() {
    return service.listar();
  }

  @GetMapping("/{id}")
  public ProyectoSdiDTO vigente(@PathVariable long id) {
    return service.vigente(id);
  }

  @GetMapping("/{id}/versiones")
  public List<VersionResumenDTO> versiones(@PathVariable long id) {
    return service.versiones(id);
  }

  @GetMapping("/{id}/versiones/{version}")
  public ProyectoSdiDTO version(@PathVariable long id, @PathVariable int version) {
    return service.version(id, version);
  }
}

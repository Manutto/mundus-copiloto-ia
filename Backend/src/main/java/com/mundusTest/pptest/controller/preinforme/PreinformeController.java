package com.mundusTest.pptest.controller.preinforme;

import com.mundusTest.pptest.dto.preinforme.MetricasDTO;
import com.mundusTest.pptest.dto.preinforme.PreinformeDTO;
import com.mundusTest.pptest.service.preinforme.PreinformeService;
import java.net.URI;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class PreinformeController {
    private static final String DOCX =
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
    private static final String XLSX =
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

    private final PreinformeService service;

    public PreinformeController(PreinformeService service) {
        this.service = service;
    }

    @PostMapping("/mundus/proyectos/{proyectoId}/preinformes")
    public ResponseEntity<PreinformeDTO> generar(@PathVariable long proyectoId) {
        PreinformeDTO p = service.iniciar(proyectoId);
        return ResponseEntity.accepted().location(URI.create("/api/mundus/preinformes/" + p.id())).body(p);
    }

    @GetMapping("/mundus/preinformes/{id}")
    public PreinformeDTO obtener(@PathVariable long id) {
        return service.obtenerConSdi(id);
    }

    @GetMapping("/mundus/preinformes/{id}/docx")
    public ResponseEntity<byte[]> docx(@PathVariable long id) {
        return archivo(service.generarDocx(id), DOCX, "preinforme-" + id + ".docx");
    }

    @GetMapping("/mundus/preinformes/{id}/faltantes.xlsx")
    public ResponseEntity<byte[]> faltantes(@PathVariable long id) {
        return archivo(service.generarExcelFaltantes(id), XLSX, "faltantes-" + id + ".xlsx");
    }

    @GetMapping("/metricas")
    public MetricasDTO metricas() {
        return service.metricas();
    }

    private static ResponseEntity<byte[]> archivo(byte[] bytes, String tipo, String nombre) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + nombre + "\"")
                .contentType(MediaType.parseMediaType(tipo))
                .body(bytes);
    }
}

package com.mundusTest.pptest.controller.Busqueda;

import com.mundusTest.pptest.service.Busqueda.BusquedaSemanticaService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/busqueda")
public class BusquedaSemanticaController {

    private BusquedaSemanticaService service = null;

    public BusquedaSemanticaController(BusquedaSemanticaService service) {
        this.service = service;
    }

    @GetMapping("/semantica")
    public ResponseEntity< List< Map< String, Object > > > buscar(
            @RequestParam String query, 
            @RequestParam(defaultValue = "5") int limite) {
        
        List< Map< String, Object > > resultados = service.buscar(query, limite);
        return ResponseEntity.ok(resultados);
    }
}

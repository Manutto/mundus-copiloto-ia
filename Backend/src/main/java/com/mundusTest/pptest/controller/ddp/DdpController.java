package com.mundusTest.pptest.controller.ddp;

import com.mundusTest.pptest.service.ddp.DdpService;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/corpus/ddp")
public class DdpController {
  private final DdpService ddp;

  public DdpController(DdpService ddp) {
    this.ddp = ddp;
  }

  @GetMapping
  public List<Map<String, Object>> listar(@RequestParam String tipologia) {
    return ddp.listar(tipologia);
  }

  @PostMapping("/sincronizar")
  public Map<String, Object> sincronizar(@RequestParam String tipologia,
      @RequestParam(defaultValue = "2") int anios, @RequestParam(defaultValue = "5") int limite) {
    return ddp.sincronizar(tipologia, anios, limite);
  }
}

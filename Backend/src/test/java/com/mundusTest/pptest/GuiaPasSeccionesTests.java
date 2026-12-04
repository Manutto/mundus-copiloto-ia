package com.mundusTest.pptest;

import static org.junit.jupiter.api.Assertions.*;

import com.mundusTest.pptest.service.datos.DatosMatrizService;
import com.mundusTest.pptest.support.datos.DatosIntegridad;
import com.mundusTest.pptest.support.datos.GuiaPasSecciones;
import java.util.*;
import org.junit.jupiter.api.Test;

class GuiaPasSeccionesTests {
  @Test
  void identificaArticuloSinConfundirGuiasGenerales() {
    assertEquals(
        "140",
        GuiaPasSecciones.articulo("Guía trámite PAS del artículo 140 del Reglamento del SEIA"));
    assertNull(GuiaPasSecciones.articulo("Guía sobre residuos y otras obras"));
  }

  @Test
  @SuppressWarnings("unchecked")
  void recortaCapitulosEntrePaginasSinUsarIndiceYConservaCondiciones() {
    var pages =
        List.of(
            new GuiaPasSecciones.Pagina(
                3, "ÍNDICE\n6. CONTENIDOS TÉCNICOS Y FORMALES ..... 20\n", List.of()),
            new GuiaPasSecciones.Pagina(
                6,
                "6. CONTENIDOS TÉCNICOS Y FORMALES\n"
                    + "6.1 Contenidos ambientales\n"
                    + "a) Plano de ubicación, cuando corresponda. 🌳\n",
                List.of("REVISAR")),
            new GuiaPasSecciones.Pagina(
                7,
                "b) Medidas para la etapa de construcción.\n"
                    + "7. OTORGAMIENTO DEL PAS\n"
                    + "La autoridad revisa los contenidos.\n"
                    + "8. ANEXOS\n"
                    + "No es parte del capítulo 7.",
                List.of()));
    var result = GuiaPasSecciones.extraer(pages);
    assertEquals(2, result.size());
    assertEquals("CONTENIDOS_TECNICOS_FORMALES", result.get(0).get("categoria"));
    var fragments = (List<Map<String, Object>>) result.get(0).get("fragmentos");
    assertEquals(2, fragments.size());
    assertTrue(fragments.get(0).get("texto").toString().contains("cuando corresponda"));
    for (var section : result)
      for (var f : (List<Map<String, Object>>) section.get("fragmentos")) {
        var p =
            pages.stream()
                .filter(x -> x.numero() == ((Number) f.get("pagina_pdf")).intValue())
                .findFirst()
                .orElseThrow();
        DatosIntegridad.verificarCita(
            p.texto(),
            (int) f.get("offset_inicio"),
            (int) f.get("offset_fin"),
            (String) f.get("texto"),
            (String) f.get("sha256_texto"));
      }
    assertFalse(fragments.get(1).get("texto").toString().contains("7. OTORGAMIENTO"));
  }

  @Test
  void pronunciamientoFavorableYNegacionNoSonOtorgamientoSectorial() {
    assertTrue(
        DatosMatrizService.clasificar("La autoridad se pronunció conforme respecto del PAS 140.")
            .contains("NO_ACREDITA_OTORGAMIENTO_SECTORIAL"));
    assertEquals(
        "INDICIO_NO_APLICABILIDAD_REVISAR_SUJETO",
        DatosMatrizService.clasificar("No aplica el PAS 140."));
    assertEquals(
        "MENCION_SIN_ESTADO_VERIFICADO",
        DatosMatrizService.clasificar(
            "El proyecto obtuvo una RCA favorable; se menciona PAS 140."));
  }
}

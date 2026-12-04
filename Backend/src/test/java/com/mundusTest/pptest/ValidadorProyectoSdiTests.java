package com.mundusTest.pptest;

import static com.mundusTest.pptest.ProyectoMundusFixtures.*;
import static org.junit.jupiter.api.Assertions.*;

import com.mundusTest.pptest.dto.mundus.CampoSdiDTO;
import com.mundusTest.pptest.dto.mundus.ProyectoSdiDTO;
import com.mundusTest.pptest.support.mundus.CatalogoSdi;
import com.mundusTest.pptest.support.mundus.RegionesChile;
import com.mundusTest.pptest.support.mundus.SolicitudInvalidaException;
import com.mundusTest.pptest.support.mundus.ValidadorProyectoSdi;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Reglas del catálogo SDI sin base de datos. */
class ValidadorProyectoSdiTests {
  private final ValidadorProyectoSdi validador =
      new ValidadorProyectoSdi(new CatalogoSdi(ProyectoMundusFixtures.MAPPER));

  @Test
  void proyectoLatCompletoEsValidoYSeNormaliza() throws Exception {
    ProyectoSdiDTO p = conCampo(lat(), "vida_util", c -> disponible(c, "50"));
    p = conCampo(p, "superficie_total", c -> disponible(c, "7,25"));
    ProyectoSdiDTO v = validador.validar(p);
    assertEquals(List.of("Biobío"), v.regiones());
    CampoSdiDTO superficie = campo(v, "superficie_total");
    assertEquals("7.25", superficie.valor(), "el número se guarda con punto decimal");
    assertEquals("1.5.3", superficie.seccionDdp(), "seccionDdp viene del catálogo");
    assertEquals("ha", superficie.unidad(), "unidad viene del catálogo");
  }

  @Test
  void pendienteSinFechaFalla() throws Exception {
    ProyectoSdiDTO p =
        conCampo(lat(), "vida_util", c -> new CampoSdiDTO(c.codigo(), null, "PENDIENTE", null, null, "Titular", null, null));
    assertErrorUnicoEn(p, "vida_util", "Pendiente: indica la fecha de entrega");
  }

  @Test
  void pendienteSinResponsableFalla() throws Exception {
    ProyectoSdiDTO p =
        conCampo(lat(), "vida_util", c -> new CampoSdiDTO(c.codigo(), null, "PENDIENTE", null, null, " ", LocalDate.of(2026, 12, 10), null));
    assertErrorUnicoEn(p, "vida_util", "Pendiente: indica el responsable");
  }

  @Test
  void noAplicaEnObligatorioFalla() throws Exception {
    ProyectoSdiDTO p =
        conCampo(lat(), "vida_util", c -> new CampoSdiDTO(c.codigo(), null, "NO_APLICA", null, null, null, null, null));
    assertErrorUnicoEn(p, "vida_util", "no admite NO_APLICA");
  }

  @Test
  void obligatorioAusenteFalla() throws Exception {
    ProyectoSdiDTO base = lat();
    List<CampoSdiDTO> sinVida = new ArrayList<>(base.campos());
    sinVida.removeIf(c -> c.codigo().equals("vida_util"));
    assertErrorUnicoEn(conCampos(base, sinVida), "vida_util", "es obligatorio");
  }

  @Test
  void obligatorioConValorInvalidoNoSumaElErrorDeAusente() throws Exception {
    ProyectoSdiDTO p = conCampo(lat(), "monto_inversion", c -> disponible(c, "1.2.3"));
    assertErrorUnicoEn(p, "monto_inversion", "no es un número válido");
  }

  @Test
  void campoDePasInactivoFalla() throws Exception {
    ProyectoSdiDTO base = lat();
    List<CampoSdiDTO> campos = new ArrayList<>(base.campos());
    campos.add(new CampoSdiDTO("pas142_planos", null, "DISPONIBLE", "planos.pdf", null, null, null, null));
    assertErrorEn(conCampos(base, campos), "pas142_planos", "PAS 142");
  }

  @Test
  void codigoInexistenteFalla() throws Exception {
    ProyectoSdiDTO base = lat();
    List<CampoSdiDTO> campos = new ArrayList<>(base.campos());
    campos.add(new CampoSdiDTO("campo_inventado", null, "DISPONIBLE", "x", null, null, null, null));
    assertErrorEn(conCampos(base, campos), "campo_inventado", "no existe");
  }

  @Test
  void descripcionBreveCortaFalla() throws Exception {
    ProyectoSdiDTO p = conCampo(lat(), "descripcion_breve", c -> disponible(c, "Línea corta."));
    assertErrorEn(p, "descripcion_breve", "al menos 200");
  }

  @ParameterizedTest
  @CsvSource({"85.000.000, 85000000", "'1.250,5', 1250.5", "1250.5, 1250.5", "'12,5', 12.5"})
  void numeroAceptaFormatoChilenoYDecimalSimple(String entrada, String esperado) throws Exception {
    ProyectoSdiDTO p = conCampo(lat(), "monto_inversion", c -> disponible(c, entrada));
    assertEquals(esperado, campo(validador.validar(p), "monto_inversion").valor());
  }

  @Test
  void numeroAmbiguoFallaConEjemplo() throws Exception {
    ProyectoSdiDTO p = conCampo(lat(), "monto_inversion", c -> disponible(c, "1.2.3"));
    assertErrorEn(p, "monto_inversion", "85.000.000");
  }

  @Test
  void regionDesconocidaFallaYAliasDelSeiaSeAceptan() throws Exception {
    ProyectoSdiDTO base = lat();
    ProyectoSdiDTO p =
        new ProyectoSdiDTO(null, null, null, null, null, base.nombre(), base.tipoIngreso(), base.tipologia(),
            List.of("Interregional"), base.comunas(), base.pasActivos(), base.campos());
    assertErrorEn(p, "regiones", "desconocida");
    assertEquals("Libertador General Bernardo O'Higgins", RegionesChile.buscar("O’Higgins").orElseThrow().nombre());
    assertEquals("VIII", RegionesChile.codigoSeia("bio bio").orElseThrow());
    assertEquals(16, RegionesChile.REGIONES.size());
  }

  /** El campo tiene exactamente un error y contiene el fragmento (sin errores duplicados). */
  private void assertErrorUnicoEn(ProyectoSdiDTO p, String campo, String fragmento) {
    var ex = assertThrows(SolicitudInvalidaException.class, () -> validador.validar(p));
    var delCampo = ex.errores().stream().filter(e -> e.get("campo").equals(campo)).toList();
    assertEquals(1, delCampo.size(), "se esperaba un solo error en " + campo + ": " + delCampo);
    assertTrue(delCampo.get(0).get("mensaje").contains(fragmento), delCampo.toString());
  }

  private void assertErrorEn(ProyectoSdiDTO p, String campo, String fragmento) {
    var ex = assertThrows(SolicitudInvalidaException.class, () -> validador.validar(p));
    assertEquals(422, ex.getStatusCode().value());
    assertTrue(
        ex.errores().stream()
            .anyMatch(e -> e.get("campo").equals(campo) && e.get("mensaje").contains(fragmento)),
        "se esperaba un error en " + campo + " con '" + fragmento + "': " + ex.errores());
  }

  private static CampoSdiDTO campo(ProyectoSdiDTO p, String codigo) {
    return p.campos().stream().filter(c -> c.codigo().equals(codigo)).findFirst().orElseThrow();
  }
}

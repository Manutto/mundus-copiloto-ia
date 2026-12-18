package com.mundusTest.pptest.service.preinforme;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mundusTest.pptest.controller.preinforme.PreinformeController;
import com.mundusTest.pptest.dto.mundus.CampoSdiDTO;
import com.mundusTest.pptest.dto.mundus.ProyectoSdiDTO;
import com.mundusTest.pptest.dto.mundus.TipologiaDTO;
import com.mundusTest.pptest.dto.preinforme.FaltanteDTO;
import com.mundusTest.pptest.dto.preinforme.MetadatosDTO;
import com.mundusTest.pptest.dto.preinforme.PreinformeDTO;
import com.mundusTest.pptest.dto.preinforme.SeccionEstructuraDTO;
import com.mundusTest.pptest.dto.preinforme.SeccionGeneradaDTO;
import com.mundusTest.pptest.repository.preinforme.PreinformeRepositorio;
import com.mundusTest.pptest.service.mundus.ProyectoMundusService;
import com.mundusTest.pptest.support.preinforme.EstructuraDdp;
import com.mundusTest.pptest.support.preinforme.GeneradorDocx;
import com.mundusTest.pptest.support.preinforme.GeneradorExcelFaltantes;
import com.mundusTest.pptest.support.preinforme.RedaccionFormulario;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class PreinformeServiceTest {
    private final ProyectoMundusService proyectos = mock(ProyectoMundusService.class);
    private final EstructuraDdp estructura = mock(EstructuraDdp.class);
    private final AsistentePort asistente = mock(AsistentePort.class);
    private final PreinformeRepositorio repo = mock(PreinformeRepositorio.class);
    private final CostoService costos = mock(CostoService.class);
    private final RedaccionFormulario formulario = mock(RedaccionFormulario.class);
    private final PreinformeService servicio = new PreinformeService(proyectos, estructura, asistente, repo,
            costos, new GeneradorDocx(), new GeneradorExcelFaltantes(), formulario);
    private final ProyectoSdiDTO proyecto = new ProyectoSdiDTO(7L, 1, "CREACION", "Consultor", null,
            "Central", "EIA", new TipologiaDTO("c", null), List.of("Biobío"), List.of("Mulchén"), List.of(),
            List.of(new CampoSdiDTO("superficie_total", "1.5.3", "DISPONIBLE", "41", "ha", null, null, null),
                    new CampoSdiDTO("plano_general", "1.5.2", "PENDIENTE", null, null, "Titular", null, null)));
    private final SeccionGeneradaDTO nota = new SeccionGeneradaDTO("1.5.3", "Ubicación EIA", "PARCIAL",
            "Borrador con datos", List.of(new FaltanteDTO("Cruces", "", "", "Consultor")),
            List.of(), new MetadatosDTO("modelo", false, 2, 3, 0, 0));

    @AfterEach
    void apagarTrabajadores() {
        servicio.cerrar();
    }

    @Test
    void devuelveLaSdiSoloCuandoElPreinformeCompletoTieneUnaVersionGuardada() {
        var enProceso = new PreinformeDTO(2, 7, 1, 1, "GENERANDO", 1, 0, List.of());
        var completo = new PreinformeDTO(2, 7, 1, 1, "COMPLETO", 1, 1, List.of(nota));
        when(repo.buscar(2)).thenReturn(Optional.of(enProceso), Optional.of(completo));
        when(proyectos.version(7, 1)).thenReturn(proyecto);
        when(asistente.versionAgente()).thenReturn("asistente-http");
        var control = new PreinformeController(servicio);

        assertTrue(control.obtener(2).sdi().isEmpty());
        verify(proyectos, never()).version(anyLong(), eq(1));

        var resultado = control.obtener(2);
        assertEquals("asistente-http", resultado.versionAgente());
        assertEquals(List.of("Plano general", "Cruces"), resultado.sdi().stream().map(fila -> fila.dato()).toList());
        verify(proyectos).version(7, 1);
    }

    @Test
    void generaLaSeccionNarrativaConDatosYLaTipologiaDelProyectoGuardado() {
        var seccion = new SeccionEstructuraDTO("1.5.3", null, "Ubicación", "Ubicación EIA",
                List.of("EIA"), List.of("superficie_total", "plano_general"), "Cruces", List.of(), true);
        when(proyectos.vigente(7)).thenReturn(proyecto);
        when(estructura.aplicables("EIA")).thenReturn(List.of(seccion));
        when(formulario.redactar(proyecto, seccion, "Ubicación EIA")).thenReturn(Optional.empty());
        when(repo.crear(7, 1, 1)).thenReturn(3L);
        when(repo.buscar(3)).thenReturn(Optional.of(new PreinformeDTO(3, 7, 1, 1, "GENERANDO", 1, 0, List.of())));
        when(costos.calcular("modelo", 2, 3)).thenReturn(BigDecimal.ONE);
        when(asistente.redactar(eq("1.5.3"), eq("Ubicación EIA"), anyString(), any(),
                eq("EIA"), anyString(), any(), any())).thenReturn(nota);

        assertEquals(3, servicio.iniciar(7).id());

        verify(asistente, timeout(3000)).redactar(eq("1.5.3"), eq("Ubicación EIA"),
                eq("Cruces | tipología c: null"), eq(Map.of("superficie_total", "41 ha")),
                eq("EIA"), anyString(), eq(List.of(new AsistentePort.Pendiente("plano_general", "plano general", "Titular"))),
                eq(new AsistentePort.ComparableDdp("Central", "c", "")));
        verify(repo, timeout(3000)).guardarSeccion(3, 0, nota, BigDecimal.ONE);
        verify(repo, timeout(3000)).marcarEstado(3, "COMPLETO");
    }
}

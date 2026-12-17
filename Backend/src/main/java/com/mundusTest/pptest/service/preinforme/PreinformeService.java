package com.mundusTest.pptest.service.preinforme;

import com.mundusTest.pptest.dto.mundus.CampoSdiDTO;
import com.mundusTest.pptest.dto.mundus.ProyectoSdiDTO;
import com.mundusTest.pptest.dto.preinforme.FaltanteDTO;
import com.mundusTest.pptest.dto.preinforme.MetricaModeloDTO;
import com.mundusTest.pptest.dto.preinforme.MetricasDTO;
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
import jakarta.annotation.PreDestroy;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Orquestación del pre-informe (B10): recorre las secciones en paralelo (4 hilos) y guarda cada una al terminar. */
@Service
public class PreinformeService {
    private static final Logger log = LoggerFactory.getLogger(PreinformeService.class);
    private static final int HILOS = 4;
    static final String COMPLETO = "COMPLETO";

    private final ProyectoMundusService proyectos;
    private final EstructuraDdp estructura;
    private final AsistentePort asistente;
    private final PreinformeRepositorio repo;
    private final CostoService costos;
    private final GeneradorDocx docx;
    private final GeneradorExcelFaltantes excel;
    private final RedaccionFormulario formulario;
    private final ExecutorService orquestador = Executors.newSingleThreadExecutor();
    private final ExecutorService pool = Executors.newFixedThreadPool(HILOS);

    public PreinformeService(
            ProyectoMundusService proyectos,
            EstructuraDdp estructura,
            AsistentePort asistente,
            PreinformeRepositorio repo,
            CostoService costos,
            GeneradorDocx docx,
            GeneradorExcelFaltantes excel,
            RedaccionFormulario formulario) {
        this.proyectos = proyectos;
        this.estructura = estructura;
        this.asistente = asistente;
        this.repo = repo;
        this.costos = costos;
        this.docx = docx;
        this.excel = excel;
        this.formulario = formulario;
    }

    /** Crea el pre-informe y devuelve de inmediato; el progreso se consulta con obtener(). */
    public PreinformeDTO iniciar(long proyectoId) {
        ProyectoSdiDTO proyecto = proyectos.vigente(proyectoId);
        List<SeccionEstructuraDTO> secciones = estructura.aplicables(proyecto.tipoIngreso());
        if (secciones.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "No hay secciones aplicables.");
        }
        long id = repo.crear(proyectoId, proyecto.version(), secciones.size());
        orquestador.submit(() -> generar(id, proyecto, secciones));
        return obtenerConSdi(id);
    }

    public PreinformeDTO obtener(long id) {
        PreinformeDTO p = repo.buscar(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Pre-informe no encontrado."));
        return new PreinformeDTO(p.id(), p.proyectoId(), p.proyectoVersion(), p.version(), p.estado(),
                p.seccionesTotal(), p.seccionesListas(), p.secciones(), asistente.versionAgente());
    }

    public PreinformeDTO obtenerConSdi(long id) {
        PreinformeDTO p = obtener(id);
        if (!COMPLETO.equals(p.estado())) return p;
        var sdi = excel.filas(proyectos.version(p.proyectoId(), p.proyectoVersion()), p);
        return new PreinformeDTO(p.id(), p.proyectoId(), p.proyectoVersion(), p.version(), p.estado(),
                p.seccionesTotal(), p.seccionesListas(), p.secciones(), p.versionAgente(), sdi);
    }

    public byte[] generarDocx(long id) {
        PreinformeDTO p = completo(id);
        return docx.generar(proyectos.version(p.proyectoId(), p.proyectoVersion()), p);
    }

    public byte[] generarExcelFaltantes(long id) {
        PreinformeDTO p = completo(id);
        return excel.generar(proyectos.version(p.proyectoId(), p.proyectoVersion()), p);
    }

    public MetricasDTO metricas() {
        long n = repo.contarCompletos();
        List<MetricaModeloDTO> porModelo = repo.metricasPorModelo();
        BigDecimal total = porModelo.stream().map(MetricaModeloDTO::costoUsd).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal promedio = n == 0 ? BigDecimal.ZERO : total.divide(BigDecimal.valueOf(n), 6, RoundingMode.HALF_UP);
        long secciones = porModelo.stream().mapToLong(MetricaModeloDTO::secciones).sum();
        double latencia = secciones == 0
                ? 0
                : porModelo.stream().mapToDouble(m -> m.latenciaPromedioMs() * m.secciones()).sum() / secciones;
        return new MetricasDTO(
                n,
                promedio,
                latencia,
                porModelo,
                promedio.multiply(BigDecimal.valueOf(12)),
                "Proyección mensual = costo promedio x 12 pre-informes (4 proyectos x 3 revisiones). "
                        + "No incluye infraestructura ni mantención.");
    }

    private PreinformeDTO completo(long id) {
        PreinformeDTO p = obtener(id);
        if (!COMPLETO.equals(p.estado())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "El pre-informe aún no termina (estado " + p.estado() + ").");
        }
        return p;
    }

    private void generar(long id, ProyectoSdiDTO proyecto, List<SeccionEstructuraDTO> secciones) {
        try {
            List<CompletableFuture<Void>> tareas = new ArrayList<>();
            for (int i = 0; i < secciones.size(); i++) {
                int orden = i;
                SeccionEstructuraDTO s = secciones.get(i);
                tareas.add(CompletableFuture.runAsync(() -> procesar(id, orden, proyecto, s), pool));
            }
            CompletableFuture.allOf(tareas.toArray(CompletableFuture[]::new)).join();
            repo.marcarEstado(id, COMPLETO);
        } catch (RuntimeException e) {
            log.error("Falló el pre-informe {}", id, e);
            repo.marcarEstado(id, "ERROR");
        }
    }

    private void procesar(long id, int orden, ProyectoSdiDTO proyecto, SeccionEstructuraDTO s) {
        String titulo = titulo(s, proyecto);
        long inicio = System.currentTimeMillis();
        SeccionGeneradaDTO resultado;
        try {
            resultado = formulario.redactar(proyecto, s, titulo).orElseGet(() -> redactar(proyecto, s, titulo));
        } catch (RuntimeException e) {
            log.warn("Sección {} del pre-informe {} falló: {}", s.codigo(), id, e.toString());
            resultado = fallida(s, titulo, e, System.currentTimeMillis() - inicio);
        }
        MetadatosDTO m = resultado.metadatos();
        BigDecimal costo = costos.calcular(m.modelo(), m.tokensEntrada(), m.tokensSalida());
        repo.guardarSeccion(id, orden, resultado, costo);
    }

    private SeccionGeneradaDTO redactar(ProyectoSdiDTO proyecto, SeccionEstructuraDTO s, String titulo) {
        var pendientes = proyecto.campos().stream()
                .filter(c -> "PENDIENTE".equals(c.estado()) && s.camposSdi().contains(c.codigo()))
                .map(c -> new AsistentePort.Pendiente(c.codigo(), c.codigo().replace('_', ' '), c.responsable()))
                .toList();
        String resumen = "%s. Región: %s. Comuna: %s. Tipología: %s.".formatted(
                proyecto.nombre(), String.join(", ", proyecto.regiones()), String.join(", ", proyecto.comunas()),
                proyecto.tipologia().descripcion());
        return asistente.redactar(s.codigo(), titulo, consulta(s, proyecto), datos(s, proyecto),
                proyecto.tipoIngreso(), resumen, pendientes,
                new AsistentePort.ComparableDdp(proyecto.nombre(), proyecto.tipologia().literal(),
                        proyecto.tipologia().descripcion() == null ? "" : proyecto.tipologia().descripcion()));
    }

    private static String titulo(SeccionEstructuraDTO s, ProyectoSdiDTO p) {
        boolean eia = "EIA".equals(p.tipoIngreso());
        return eia && s.tituloEia() != null && !s.tituloEia().isBlank() ? s.tituloEia() : s.titulo();
    }

    private static String consulta(SeccionEstructuraDTO s, ProyectoSdiDTO p) {
        return s.consultaBase() + " | tipología " + p.tipologia().literal() + ": " + p.tipologia().descripcion();
    }

    /** Solo los campos DISPONIBLE de esta sección: las cifras del proyecto salen únicamente de la SDI. */
    private static Map<String, Object> datos(SeccionEstructuraDTO s, ProyectoSdiDTO p) {
        Map<String, Object> datos = new LinkedHashMap<>();
        for (CampoSdiDTO c : p.campos()) {
            if (c == null || !"DISPONIBLE".equals(c.estado()) || c.valor() == null) continue;
            if (s.camposSdi().contains(c.codigo())) {
                datos.put(c.codigo(), c.unidad() == null ? c.valor() : c.valor() + " " + c.unidad());
            }
        }
        return datos;
    }

    private static SeccionGeneradaDTO fallida(SeccionEstructuraDTO s, String titulo, RuntimeException e, long ms) {
        return new SeccionGeneradaDTO(
                s.codigo(),
                titulo,
                "SIN_INFORMACION",
                "[PENDIENTE: no se pudo generar esta sección]",
                List.of(new FaltanteDTO(titulo, "Falló la generación automática (" + e.getClass().getSimpleName() + ").",
                        "Reintentar la generación", "Equipo")),
                List.of(),
                new MetadatosDTO("error", false, 0, 0, ms, 0));
    }

    @PreDestroy
    void cerrar() {
        orquestador.shutdownNow();
        pool.shutdownNow();
    }
}

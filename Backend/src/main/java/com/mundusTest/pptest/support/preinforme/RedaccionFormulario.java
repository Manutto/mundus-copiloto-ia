package com.mundusTest.pptest.support.preinforme;

import com.mundusTest.pptest.dto.mundus.CampoSdiDTO;
import com.mundusTest.pptest.dto.mundus.ProyectoSdiDTO;
import com.mundusTest.pptest.dto.preinforme.MetadatosDTO;
import com.mundusTest.pptest.dto.preinforme.SeccionEstructuraDTO;
import com.mundusTest.pptest.dto.preinforme.SeccionGeneradaDTO;
import com.mundusTest.pptest.support.mundus.CatalogoSdi;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

@Component
public class RedaccionFormulario {
    private static final Set<String> SECCIONES = Set.of("1.3.5", "1.3.6", "1.3.7", "1.3.8", "1.5.3", "1.7.2");
    private static final Set<String> CAMPOS_PLAZOS = Set.of("cronograma_general", "fechas_hitos", "cronograma_cierre");
    private static final Pattern CIFRA = Pattern.compile("\\p{Nd}");
    private final CatalogoSdi catalogo;

    public RedaccionFormulario(CatalogoSdi catalogo) {
        this.catalogo = catalogo;
    }

    public Optional<SeccionGeneradaDTO> redactar(ProyectoSdiDTO proyecto, SeccionEstructuraDTO seccion, String titulo) {
        var campos = proyecto.campos().stream()
                .filter(c -> c != null && seccion.camposSdi().contains(c.codigo()))
                .toList();
        var disponibles = campos.stream()
                .filter(c -> "DISPONIBLE".equals(c.estado()) && c.valor() != null && !c.valor().isBlank())
                .toList();
        if (!SECCIONES.contains(seccion.codigo())
                && disponibles.stream().noneMatch(c -> CAMPOS_PLAZOS.contains(c.codigo()) || CIFRA.matcher(c.valor()).find())) {
            return Optional.empty();
        }
        var texto = new ArrayList<String>();
        if ("1.3.4".equals(seccion.codigo())) {
            texto.add("Tipología de ingreso: " + proyecto.tipologia().literal() + " " + proyecto.tipologia().descripcion());
        }
        for (CampoSdiDTO c : disponibles) {
            String unidad = c.unidad() == null || c.unidad().isBlank() ? "" : " " + c.unidad();
            texto.add(etiqueta(c) + ": " + c.valor() + unidad);
        }
        var pendientes = campos.stream().filter(c -> "PENDIENTE".equals(c.estado())).toList();
        pendientes.forEach(c -> texto.add("[PENDIENTE: " + etiqueta(c) + "]"));
        if (texto.isEmpty()) {
            return Optional.empty();
        }
        String estado = disponibles.isEmpty() ? "SIN_INFORMACION" : pendientes.isEmpty() ? "RESPALDADA" : "PARCIAL";
        return Optional.of(new SeccionGeneradaDTO(seccion.codigo(), titulo, estado,
                String.join("\n", texto), List.of(), List.of(), new MetadatosDTO("formulario", false, 0, 0, 0, 0)));
    }

    private String etiqueta(CampoSdiDTO campo) {
        var def = catalogo.campo(campo.codigo());
        return def == null ? GeneradorExcelFaltantes.humanizar(campo.codigo()) : def.etiqueta();
    }
}

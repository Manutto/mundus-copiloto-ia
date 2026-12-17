package com.mundusTest.pptest.support.preinforme;

import com.mundusTest.pptest.dto.mundus.CampoSdiDTO;
import com.mundusTest.pptest.dto.mundus.ProyectoSdiDTO;
import com.mundusTest.pptest.dto.preinforme.FaltanteDTO;
import com.mundusTest.pptest.dto.preinforme.FilaSdiDTO;
import com.mundusTest.pptest.dto.preinforme.FilaSdiDTO.Origen;
import com.mundusTest.pptest.dto.preinforme.PreinformeDTO;
import com.mundusTest.pptest.dto.preinforme.SeccionGeneradaDTO;
import com.mundusTest.pptest.support.mundus.CatalogoSdi;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFFont;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
public class GeneradorExcelFaltantes {
    static final String[] COLUMNAS = {
            "Sección DdP", "Información requerida", "Estado", "Observación", "Responsable", "Plazo",
            "Decisión que depende de este dato", "Origen", "Fuentes"
    };
    private static final int[] ANCHOS = {14, 45, 12, 45, 20, 14, 62, 24, 72};

    private final Map<String, String> etiquetas;

    public GeneradorExcelFaltantes() {
        this(Map.of());
    }

    @Autowired
    public GeneradorExcelFaltantes(CatalogoSdi catalogo, JsonMapper mapper) {
        this(etiquetasDe(catalogo, mapper));
    }

    GeneradorExcelFaltantes(Map<String, String> etiquetas) {
        this.etiquetas = etiquetas;
    }

    public byte[] generar(ProyectoSdiDTO proyecto, PreinformeDTO preinforme) {
        try (XSSFWorkbook libro = new XSSFWorkbook();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet hoja = libro.createSheet("Faltantes");
            CellStyle cabecera = estiloCabecera(libro);
            CellStyle texto = libro.createCellStyle();
            texto.setWrapText(true);

            Row fila0 = hoja.createRow(0);
            for (int i = 0; i < COLUMNAS.length; i++) {
                fila0.createCell(i).setCellValue(COLUMNAS[i]);
                fila0.getCell(i).setCellStyle(cabecera);
                hoja.setColumnWidth(i, ANCHOS[i] * 256);
            }

            int numero = 1;
            for (FilaSdiDTO fila : filas(proyecto, preinforme)) {
                Row r = hoja.createRow(numero++);
                String[] valores = {fila.seccion(), fila.dato(), "Pendiente", fila.observacion(),
                        fila.responsable(), fila.plazo(), fila.decision(), fila.origen().etiqueta(),
                        fila.fuentes().stream().map(f -> f.titulo() + " — " + f.url())
                                .collect(Collectors.joining("\n"))};
                for (int i = 0; i < valores.length; i++) {
                    r.createCell(i).setCellValue(valores[i] == null ? "" : valores[i]);
                    r.getCell(i).setCellStyle(texto);
                }
            }
            libro.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public List<FilaSdiDTO> filas(ProyectoSdiDTO proyecto, PreinformeDTO preinforme) {
        Map<String, List<String>> infosPorSeccion = new HashMap<>();
        Map<String, CampoSdiDTO> primeroPorSeccion = new HashMap<>();
        List<FilaSdiDTO> filas = new ArrayList<>();
        for (CampoSdiDTO c : proyecto.campos()) {
            if (c == null || !"PENDIENTE".equals(c.estado())) continue;
            String seccion = c.seccionDdp() == null ? "-" : c.seccionDdp();
            String info = etiqueta(c.codigo());
            if (repetido(infosPorSeccion, seccion, info)) continue;
            infosPorSeccion.computeIfAbsent(seccion, k -> new ArrayList<>()).add(clave(seccion, info));
            primeroPorSeccion.putIfAbsent(seccion, c);
            filas.add(new FilaSdiDTO(seccion, info, c.observacion(), c.responsable(),
                    c.fechaEntrega() == null ? "" : c.fechaEntrega().toString(),
                    decision(seccion, c.codigo()), Origen.FORMULARIO, List.of()));
        }
        for (SeccionGeneradaDTO s : preinforme.secciones()) {
            boolean errorGeneracion = s.metadatos() != null && "error".equals(s.metadatos().modelo());
            for (FaltanteDTO f : s.faltantes()) {
                if (f.dato() == null || f.dato().isBlank()) continue;
                String info = f.dato().strip().replaceFirst("(?i)^\\[pendiente\\s*:\\s*(.+?)\\]$", "$1");
                if (repetido(infosPorSeccion, s.codigo(), info)) continue;
                infosPorSeccion.computeIfAbsent(s.codigo(), k -> new ArrayList<>()).add(clave(s.codigo(), info));
                CampoSdiDTO ref = primeroPorSeccion.get(s.codigo());
                String responsable = f.responsableSugerido() != null && !f.responsableSugerido().isBlank()
                        ? f.responsableSugerido()
                        : (ref == null ? "" : ref.responsable());
                String plazo = ref == null || ref.fechaEntrega() == null ? "" : ref.fechaEntrega().toString();
                if (!f.fuentes().isEmpty()) {
                    filas.add(new FilaSdiDTO(s.codigo(), info, f.motivo(), f.responsableSugerido(), "",
                            f.decisionDependiente(), Origen.REVISION_DOCUMENTADA, f.fuentes()));
                } else {
                    filas.add(new FilaSdiDTO(s.codigo(), info, f.motivo(), responsable, plazo,
                            errorGeneracion ? "Reintentar la generación o completar la sección manualmente."
                                    : decision(s.codigo(), info),
                            errorGeneracion ? Origen.ERROR_GENERACION : Origen.SUGERENCIA, List.of()));
                }
            }
        }
        return filas;
    }

    private String etiqueta(String codigo) {
        String e = etiquetas.get(codigo);
        return e == null || e.isBlank() ? humanizar(codigo) : e;
    }

    private static boolean repetido(Map<String, List<String>> vistos, String seccion, String info) {
        String n = clave(seccion, info);
        for (String previo : vistos.getOrDefault(seccion, List.of())) {
            if (previo.equals(n)) return true;
        }
        return false;
    }

    private static String clave(String seccion, String info) {
        String texto = normalizar(info);
        if (!"1.5.3".equals(seccion)) return texto;
        return switch (texto.replaceFirst("\\.$", "")) {
            case "superficie total", "superficie del proyecto", "superficie total del proyecto",
                    "superficie total afectada", "superficie total afectada por el proyecto" -> "superficie total";
            default -> texto;
        };
    }

    private static String decision(String seccion, String dato) {
        String campo = normalizar(dato).replace('_', ' ');
        if (campo.contains("plano") || campo.contains("kmz")) {
            return "Delimitar el emplazamiento de las obras y verificar cruces o interferencias.";
        }
        if (campo.contains("antecedentes legales") || "1.2.1".equals(seccion) || "1.2.2".equals(seccion)) {
            return "Confirmar la titularidad y quién puede representar al proyecto en la tramitación.";
        }
        if ("1.10".equals(seccion)) {
            if (campo.contains("evacuacion") || campo.contains("cierre inmediato")) {
                return "Fijar cuándo se activa la parada de emergencia y cómo se evacúa el personal.";
            }
            if (campo.contains("monitoreo") || campo.contains("evaluacion")) {
                return "Fijar qué eventos se vigilan, con qué frecuencia y cuándo se activa la alerta.";
            }
            if (campo.contains("equipo") || campo.contains("vehiculo")) {
                return "Dimensionar los recursos y el tiempo de respuesta ante una emergencia.";
            }
        }
        if (campo.contains("contingencia") || campo.contains("emergencia")) {
            return "Definir las medidas de prevención y el procedimiento de respuesta para cada riesgo identificado.";
        }
        if (campo.contains("superficie") || campo.contains("area de")) {
            return "Delimitar el área de intervención y distinguir la ocupación temporal de la permanente.";
        }
        if (campo.contains("fecha") || campo.contains("cronograma") || campo.contains("hito")) {
            return "Fijar los hitos de inicio y término de la fase y ordenar las actividades que dependen de ellos.";
        }
        if (campo.contains("mano de obra") || campo.contains("dotacion")) {
            return "Dimensionar los servicios para trabajadores y el transporte durante la fase.";
        }
        if (campo.contains("residuo")) {
            return "Dimensionar el acopio y definir el retiro y el destino de los residuos.";
        }
        if (campo.contains("poda")) {
            return "Fijar los trabajos de manejo de vegetación necesarios para mantener la franja de seguridad.";
        }
        if (campo.contains("inspeccion")) {
            return "Fijar los intervalos de control y programar las intervenciones de mantenimiento.";
        }
        return switch (seccion) {
            case "1.3.4" -> "Confirmar la tipología de ingreso a partir de las características de las obras.";
            case "1.3.5" -> "Validar el monto de inversión que se declarará para el proyecto.";
            case "1.3.6" -> "Fijar el horizonte de operación y cuándo se evaluará el cierre.";
            case "1.5.1", "1.5.2", "1.5.3" -> "Precisar el emplazamiento y delimitar el área de intervención.";
            case "1.5.4" -> "Definir qué accesos se usarán y cuáles requieren habilitación o mejoras.";
            case "1.6.1", "1.6.2", "1.7.1" -> "Definir la configuración y el alcance de las obras que se describirán.";
            case "1.7.5" -> "Dimensionar los suministros de faena y su infraestructura de apoyo.";
            case "1.7.8" -> "Dimensionar el acopio y definir el retiro y el destino de los residuos de construcción.";
            case "1.7.9" -> "Dimensionar el tratamiento de efluentes y definir su descarga o retiro.";
            case "1.7.10" -> "Definir las condiciones de almacenamiento y manejo de las sustancias.";
            case "1.8.1", "1.8.5" -> "Definir las condiciones de operación y las actividades de mantención.";
            case "1.9.1", "1.9.2", "1.9.3" -> "Definir la secuencia de desmantelamiento y restitución del terreno.";
            case "1.10" -> "Determinar las medidas de prevención y el criterio que activa la respuesta ante ese riesgo.";
            default -> "Confirmar con el profesional qué parte de la sección " + seccion + " depende de «" + dato + "».";
        };
    }

    @SuppressWarnings("unchecked")
    private static Map<String, String> etiquetasDe(CatalogoSdi catalogo, JsonMapper mapper) {
        Map<String, String> mapa = new HashMap<>();
        Object crudo = mapper.convertValue(catalogo.catalogo(), Object.class);
        List<?> lista = crudo instanceof List<?> l ? l
                : crudo instanceof Map<?, ?> m && m.get("campos") instanceof List<?> c ? c : List.of();
        for (Object o : lista) {
            if (o instanceof Map<?, ?> campo
                    && campo.get("codigo") instanceof String cod
                    && campo.get("etiqueta") instanceof String et) {
                mapa.put(cod, et);
            }
        }
        return mapa;
    }

    private static CellStyle estiloCabecera(XSSFWorkbook libro) {
        CellStyle estilo = libro.createCellStyle();
        XSSFFont fuente = libro.createFont();
        fuente.setBold(true);
        estilo.setFont(fuente);
        estilo.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
        estilo.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        return estilo;
    }

    static String humanizar(String codigo) {
        String t = codigo.replace('_', ' ');
        return t.isEmpty() ? t : Character.toUpperCase(t.charAt(0)) + t.substring(1);
    }

    private static String normalizar(String texto) {
        String base = (texto == null ? "" : texto).toLowerCase(Locale.ROOT);
        return Normalizer.normalize(base, Normalizer.Form.NFD).replaceAll("\\p{M}", "").trim();
    }
}

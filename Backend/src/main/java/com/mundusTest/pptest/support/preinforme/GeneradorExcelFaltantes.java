package com.mundusTest.pptest.support.preinforme;

import com.mundusTest.pptest.dto.mundus.CampoSdiDTO;
import com.mundusTest.pptest.dto.mundus.ProyectoSdiDTO;
import com.mundusTest.pptest.dto.preinforme.FaltanteDTO;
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
            "Sección DdP", "Información requerida", "Estado", "Observación o decisión dependiente", "Responsable", "Plazo"
    };
    private static final int[] ANCHOS = {14, 45, 12, 60, 20, 14};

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

            Map<String, List<String>> infosPorSeccion = new HashMap<>();
            Map<String, CampoSdiDTO> primeroPorSeccion = new HashMap<>();
            int fila = 1;
            for (CampoSdiDTO c : proyecto.campos()) {
                if (c == null || !"PENDIENTE".equals(c.estado())) continue;
                String seccion = c.seccionDdp() == null ? "-" : c.seccionDdp();
                String info = etiqueta(c.codigo());
                if (repetido(infosPorSeccion, seccion, info)) continue;
                infosPorSeccion.computeIfAbsent(seccion, k -> new ArrayList<>()).add(normalizar(info));
                primeroPorSeccion.putIfAbsent(seccion, c);
                fila = escribir(hoja, texto, fila, seccion, info, c.observacion(), c.responsable(),
                        c.fechaEntrega() == null ? "" : c.fechaEntrega().toString());
            }
            for (SeccionGeneradaDTO s : preinforme.secciones()) {
                for (FaltanteDTO f : s.faltantes()) {
                    if (repetido(infosPorSeccion, s.codigo(), f.dato())) continue;
                    infosPorSeccion.computeIfAbsent(s.codigo(), k -> new ArrayList<>()).add(normalizar(f.dato()));
                    CampoSdiDTO ref = primeroPorSeccion.get(s.codigo());
                    String obs = f.decisionDependiente() == null || f.decisionDependiente().isBlank()
                            ? f.motivo()
                            : f.motivo() + " Decisión que depende de este dato: " + f.decisionDependiente();
                    String responsable = f.responsableSugerido() != null && !f.responsableSugerido().isBlank()
                            ? f.responsableSugerido()
                            : (ref == null ? "" : ref.responsable());
                    String plazo = ref == null || ref.fechaEntrega() == null ? "" : ref.fechaEntrega().toString();
                    fila = escribir(hoja, texto, fila, s.codigo(), f.dato(), obs, responsable, plazo);
                }
            }
            libro.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private String etiqueta(String codigo) {
        String e = etiquetas.get(codigo);
        return e == null || e.isBlank() ? humanizar(codigo) : e;
    }

    private static boolean repetido(Map<String, List<String>> vistos, String seccion, String info) {
        String n = normalizar(info);
        for (String previo : vistos.getOrDefault(seccion, List.of())) {
            if (previo.equals(n)) return true;
        }
        return false;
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

    private static int escribir(Sheet hoja, CellStyle estilo, int fila, String seccion, String info, String observacion, String responsable, String plazo) {
        Row r = hoja.createRow(fila);
        String[] valores = {seccion, info, "Pendiente", observacion == null ? "" : observacion,
                responsable == null ? "" : responsable, plazo};
        for (int i = 0; i < valores.length; i++) {
            r.createCell(i).setCellValue(valores[i]);
            r.getCell(i).setCellStyle(estilo);
        }
        return fila + 1;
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

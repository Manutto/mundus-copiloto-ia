package com.mundusTest.pptest.support.preinforme;

import com.mundusTest.pptest.dto.mundus.CampoSdiDTO;
import com.mundusTest.pptest.dto.mundus.ProyectoSdiDTO;
import com.mundusTest.pptest.dto.preinforme.FaltanteDTO;
import com.mundusTest.pptest.dto.preinforme.PreinformeDTO;
import com.mundusTest.pptest.dto.preinforme.SeccionGeneradaDTO;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.text.Normalizer;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFFont;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;

/** Excel de faltantes con las columnas de la SDI (B12). Une los PENDIENTE de la SDI con los del LLM. */
@Component
public class GeneradorExcelFaltantes {
    static final String[] COLUMNAS = {
            "Sección DdP", "Información requerida", "Estado", "Observación o decisión dependiente", "Responsable", "Plazo"
    };
    private static final int[] ANCHOS = {14, 45, 12, 60, 20, 14};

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

            Set<String> vistos = new HashSet<>();
            int fila = 1;
            for (CampoSdiDTO c : proyecto.campos()) {
                if (c == null || !"PENDIENTE".equals(c.estado())) continue;
                String seccion = c.seccionDdp() == null ? "-" : c.seccionDdp();
                String info = humanizar(c.codigo());
                if (!vistos.add(clave(seccion, info))) continue;
                fila = escribir(hoja, texto, fila, seccion, info, c.observacion(), c.responsable(),
                        c.fechaEntrega() == null ? "" : c.fechaEntrega().toString());
            }
            for (SeccionGeneradaDTO s : preinforme.secciones()) {
                for (FaltanteDTO f : s.faltantes()) {
                    if (!vistos.add(clave(s.codigo(), f.dato()))) continue;
                    String obs = f.decisionDependiente() == null || f.decisionDependiente().isBlank()
                            ? f.motivo()
                            : f.motivo() + " Decisión que depende de este dato: " + f.decisionDependiente();
                    fila = escribir(hoja, texto, fila, s.codigo(), f.dato(), obs, f.responsableSugerido(), "");
                }
            }
            libro.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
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

    private static String clave(String seccion, String info) {
        String base = (seccion + "|" + info).toLowerCase(Locale.ROOT);
        return Normalizer.normalize(base, Normalizer.Form.NFD).replaceAll("\\p{M}", "").trim();
    }
}

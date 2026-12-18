package com.mundusTest.pptest.support.preinforme;

import com.mundusTest.pptest.dto.mundus.ProyectoSdiDTO;
import com.mundusTest.pptest.dto.preinforme.PreinformeDTO;
import com.mundusTest.pptest.dto.preinforme.SeccionGeneradaDTO;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigInteger;
import java.time.LocalDate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.poi.xwpf.usermodel.BreakType;
import org.apache.poi.xwpf.usermodel.ParagraphAlignment;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFHeader;
import org.apache.poi.xwpf.model.XWPFHeaderFooterPolicy;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFRun;
import org.apache.poi.xwpf.usermodel.XWPFStyle;
import org.apache.poi.xwpf.usermodel.XWPFStyles;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTPPrGeneral;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTRPr;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTSimpleField;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTStyle;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.STStyleType;
import org.springframework.stereotype.Component;

@Component
public class GeneradorDocx {
    static final String AVISO = "Información referencial elaborada con los antecedentes del titular.";
    private static final Pattern PENDIENTE = Pattern.compile("\\[PENDIENTE[^\\]]*\\]");

    public byte[] generar(ProyectoSdiDTO proyecto, PreinformeDTO preinforme) {
        try (XWPFDocument doc = new XWPFDocument();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            definirEstilo(doc, "Heading1", "heading 1", 0, 32);
            definirEstilo(doc, "Heading2", "heading 2", 1, 28);
            definirEstilo(doc, "Heading3", "heading 3", 2, 24);
            encabezado(doc);
            portada(doc, proyecto, preinforme);
            indice(doc);
            for (SeccionGeneradaDTO s : preinforme.secciones()) {
                seccion(doc, s);
            }
            alertas(doc, preinforme);
            doc.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void alertas(XWPFDocument doc, PreinformeDTO preinforme) {
        var conAlertas = preinforme.secciones().stream()
                .filter(s -> s.faltantes().stream().anyMatch(f -> !f.fuentes().isEmpty())).toList();
        if (conAlertas.isEmpty()) return;
        var encabezado = doc.createParagraph();
        encabezado.setPageBreak(true);
        var titulo = encabezado.createRun();
        titulo.setText("Puntos para revisión profesional");
        titulo.setBold(true);
        for (var seccion : conAlertas) {
            for (var alerta : seccion.faltantes()) {
                if (alerta.fuentes().isEmpty()) continue;
                doc.createParagraph().createRun().setText(seccion.codigo() + " · " + alerta.dato());
                doc.createParagraph().createRun().setText(alerta.motivo() + " " + alerta.decisionDependiente());
                var fuentes = doc.createParagraph();
                for (var fuente : alerta.fuentes()) {
                    var enlace = fuentes.createHyperlinkRun(fuente.url());
                    enlace.setText(fuente.titulo());
                    enlace.setColor("17574B");
                    enlace.addBreak();
                }
            }
        }
    }

    private static void encabezado(XWPFDocument doc) {
        XWPFHeaderFooterPolicy politica = doc.createHeaderFooterPolicy();
        XWPFHeader cabecera = politica.createHeader(XWPFHeaderFooterPolicy.DEFAULT);
        XWPFRun run = cabecera.createParagraph().createRun();
        run.setItalic(true);
        run.setFontSize(9);
        run.setText(AVISO);
    }

    private static void portada(XWPFDocument doc, ProyectoSdiDTO proyecto, PreinformeDTO pre) {
        centrado(doc, "Capítulo 1: Descripción de Proyecto", 24, true);
        centrado(doc, proyecto.nombre(), 18, false);
        centrado(doc, "Tipo de ingreso: " + proyecto.tipoIngreso(), 12, false);
        centrado(doc, "Versión del pre-informe: " + pre.version() + " (proyecto v" + pre.proyectoVersion() + ")", 12, false);
        centrado(doc, "Fecha: " + LocalDate.now(), 12, false);
        centrado(doc, AVISO, 11, false).createRun().addBreak(BreakType.PAGE);
    }

    private static XWPFParagraph centrado(XWPFDocument doc, String texto, int tamano, boolean negrita) {
        XWPFParagraph p = doc.createParagraph();
        p.setAlignment(ParagraphAlignment.CENTER);
        p.setSpacingAfter(300);
        XWPFRun r = p.createRun();
        r.setText(texto);
        r.setFontSize(tamano);
        r.setBold(negrita);
        return p;
    }

    /** Campo de índice de Word: al abrir el archivo, Ctrl+A y F9 lo rellenan con los títulos. */
    private static void indice(XWPFDocument doc) {
        XWPFParagraph titulo = doc.createParagraph();
        XWPFRun r = titulo.createRun();
        r.setBold(true);
        r.setFontSize(16);
        r.setText("Índice");
        XWPFParagraph p = doc.createParagraph();
        CTSimpleField campo = p.getCTP().addNewFldSimple();
        campo.setInstr("TOC \\o \"1-3\" \\h \\z \\u");
        p.createRun().addBreak(BreakType.PAGE);
    }

    private static void seccion(XWPFDocument doc, SeccionGeneradaDTO s) {
        int nivel = Math.min(3, s.codigo().split("\\.").length);
        XWPFParagraph titulo = doc.createParagraph();
        titulo.setStyle("Heading" + nivel);
        titulo.createRun().setText(s.codigo() + " " + s.titulo());
        for (String linea : s.texto().split("\\R+")) {
            if (linea.isBlank()) continue;
            XWPFParagraph p = doc.createParagraph();
            p.setAlignment(ParagraphAlignment.BOTH);
            escribir(p, linea.trim());
        }
    }

    /** Los [PENDIENTE: ...] se resaltan en amarillo. */
    static void escribir(XWPFParagraph p, String texto) {
        Matcher m = PENDIENTE.matcher(texto);
        int pos = 0;
        while (m.find()) {
            if (m.start() > pos) p.createRun().setText(texto.substring(pos, m.start()));
            XWPFRun r = p.createRun();
            r.setText(m.group());
            r.setBold(true);
            r.setTextHighlightColor("yellow");
            pos = m.end();
        }
        if (pos < texto.length()) p.createRun().setText(texto.substring(pos));
    }

    private static void definirEstilo(XWPFDocument doc, String id, String nombre, int nivel, int mediosPuntos) {
        XWPFStyles estilos = doc.createStyles();
        CTStyle ct = CTStyle.Factory.newInstance();
        ct.setStyleId(id);
        ct.setType(STStyleType.PARAGRAPH);
        ct.addNewName().setVal(nombre);
        ct.addNewBasedOn().setVal("Normal");
        ct.addNewNext().setVal("Normal");
        ct.addNewQFormat();
        CTPPrGeneral ppr = ct.addNewPPr();
        ppr.addNewKeepNext();
        ppr.addNewOutlineLvl().setVal(BigInteger.valueOf(nivel));
        CTRPr rpr = ct.addNewRPr();
        rpr.addNewB();
        rpr.addNewSz().setVal(BigInteger.valueOf(mediosPuntos));
        estilos.addStyle(new XWPFStyle(ct));
    }
}

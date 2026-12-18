package com.mundusTest.pptest.support.mundus;

import com.mundusTest.pptest.dto.mundus.CampoSdiDTO;
import java.io.IOException;
import java.text.Normalizer;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.apache.poi.ooxml.POIXMLException;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Component
public class ImportadorSdi {
    private static final Set<String> ESTADOS = Set.of("DISPONIBLE", "PENDIENTE", "NO_APLICA");
    private static final Map<String, String> FASES = Map.of(
            "2. fase de construccion", "construccion",
            "2. fase de operacion", "operacion",
            "3. fase de cierre", "cierre");
    private static final Map<String, String> ETIQUETAS = Map.ofEntries(
            Map.entry("nombre del proyecto", "nombre_proyecto"),
            Map.entry("identificacion de titular", "titular"),
            Map.entry("representante legal", "representante_legal"),
            Map.entry("cronograma general del proyecto", "cronograma_general"),
            Map.entry("fechas e hitos de inicio", "fechas_hitos"),
            Map.entry("requerimientos y cuantificacion de insumos", "insumos_construccion"),
            Map.entry("en general, indicar tipo, cantidad de residuos", "residuos_construccion"),
            Map.entry("tipo, cantidad de residuos a generar", "residuos_operacion"),
            Map.entry("cronograma y duracion de la fase de cierre", "cronograma_cierre"),
            Map.entry("monto de inversion", "monto_inversion"),
            Map.entry("vida util del proyecto", "vida_util"),
            Map.entry("camino de acceso al proyecto", "camino_acceso"),
            Map.entry("descripcion de partes, obras y/o acciones permanentes", "obras_permanentes"),
            Map.entry("descripcion de obras y/o acciones temporales", "obras_temporales"),
            Map.entry("detalle tecnico de las acciones contempladas", "acciones_construccion"),
            Map.entry("descripcion de partes, obras y acciones asociados a la fase de operacion", "obras_operacion"),
            Map.entry("detalle del proceso de operacion del proyecto", "proceso_operacion"),
            Map.entry("descripcion de las actividades de mantencion", "mantencion_operacion"),
            Map.entry("descripcion de partes, obras y acciones asociados a la fase de cierre", "obras_cierre"),
            Map.entry("descripcion breve del proyecto", "descripcion_breve"),
            Map.entry("objetivo general del proyecto", "objetivo_proyecto"),
            Map.entry("superficie total del proyecto", "superficie_total"));

    private final CatalogoSdi catalogo;

    public ImportadorSdi(CatalogoSdi catalogo) {
        this.catalogo = catalogo;
    }

    public List<CampoSdiDTO> leer(MultipartFile archivo) {
        var formato = new DataFormatter(Locale.ROOT, true);
        Map<String, CampoSdiDTO> campos = new LinkedHashMap<>();
        try (var libro = new XSSFWorkbook(archivo.getInputStream())) {
            var hoja = libro.getSheet("Descripción de Proyecto");
            if (hoja == null) throw invalido("Falta la hoja Descripción de Proyecto.");
            String fase = "";
            for (var fila : hoja) {
                String etiqueta = Normalizer.normalize(formato.formatCellValue(fila.getCell(0)), Normalizer.Form.NFD)
                        .replaceAll("\\p{M}", "").trim().toLowerCase(Locale.ROOT);
                fase = FASES.getOrDefault(etiqueta, fase);
                String codigo = !fase.isEmpty() && etiqueta.startsWith("mano de obra requerida y jornada laboral")
                        ? "mano_obra_" + fase : ETIQUETAS.entrySet().stream()
                                .filter(e -> etiqueta.startsWith(e.getKey())).map(Map.Entry::getValue).findFirst().orElse(null);
                if (codigo == null) continue;
                String valor = formato.formatCellValue(fila.getCell(3)).strip();
                String estado = formato.formatCellValue(fila.getCell(2)).strip().toUpperCase(Locale.ROOT)
                        .replace(' ', '_');
                if (estado.isEmpty() && valor.isEmpty()) continue;
                if (estado.isEmpty()) estado = "DISPONIBLE";
                if (!ESTADOS.contains(estado)) throw invalido("Estado desconocido en la fila " + (fila.getRowNum() + 1));
                if (campos.containsKey(codigo)) throw invalido("El campo " + codigo + " aparece más de una vez.");
                var def = catalogo.campo(codigo);
                campos.put(codigo, new CampoSdiDTO(codigo, def.seccionDdp(), estado,
                        "DISPONIBLE".equals(estado) ? valor : null, def.unidad(),
                        formato.formatCellValue(fila.getCell(4)).strip(), fecha(fila.getCell(5), formato),
                        formato.formatCellValue(fila.getCell(1)).strip()));
            }
        } catch (IOException | IllegalArgumentException | java.time.DateTimeException | POIXMLException ex) {
            throw invalido("No se pudo leer la matriz XLSX o su plazo. Usa una fecha de Excel o AAAA-MM-DD.");
        }
        if (campos.isEmpty()) throw invalido("La matriz no contiene campos SDI compatibles con datos o estados.");
        return List.copyOf(campos.values());
    }

    private static LocalDate fecha(Cell celda, DataFormatter formato) {
        if (celda != null && celda.getCellType() == CellType.NUMERIC
                && DateUtil.isCellDateFormatted(celda)) {
            return celda.getLocalDateTimeCellValue().toLocalDate();
        }
        String texto = formato.formatCellValue(celda).strip();
        return texto.isEmpty() ? null : LocalDate.parse(texto);
    }

    private static ResponseStatusException invalido(String mensaje) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, mensaje);
    }
}

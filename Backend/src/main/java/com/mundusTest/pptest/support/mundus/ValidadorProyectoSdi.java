package com.mundusTest.pptest.support.mundus;

import static com.mundusTest.pptest.support.mundus.SolicitudInvalidaException.error;

import com.mundusTest.pptest.dto.mundus.CampoSdiDTO;
import com.mundusTest.pptest.dto.mundus.ProyectoSdiDTO;
import com.mundusTest.pptest.dto.mundus.TipologiaDTO;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Valida un proyecto contra el catálogo SDI y devuelve una copia normalizada: seccionDdp y unidad del
 * catálogo, regiones con su nombre oficial y números con punto decimal. Junta todos los errores en
 * una sola respuesta 422.
 */
@Component
public class ValidadorProyectoSdi {
  private static final Pattern LITERAL = Pattern.compile("^[a-s](\\.\\d+)*$");
  /** Un solo separador decimal, punto o coma: "1250.5", "12,5", "7,25". */
  private static final Pattern NUMERO = Pattern.compile("^-?\\d+([.,]\\d+)?$");
  /** Formato chileno: puntos de miles y coma decimal opcional: "85.000.000", "1.250,5". */
  private static final Pattern NUMERO_CHILENO = Pattern.compile("^-?\\d{1,3}(\\.\\d{3})+(,\\d+)?$");
  private final CatalogoSdi catalogo;

  public ValidadorProyectoSdi(CatalogoSdi catalogo) {
    this.catalogo = catalogo;
  }

  public ProyectoSdiDTO validar(ProyectoSdiDTO p) {
    List<Map<String, String>> errores = new ArrayList<>();
    if (p.nombre() == null || p.nombre().isBlank()) errores.add(error("nombre", "es obligatorio"));
    if (!"DIA".equals(p.tipoIngreso()) && !"EIA".equals(p.tipoIngreso())) {
      errores.add(error("tipoIngreso", "debe ser DIA o EIA"));
    }
    TipologiaDTO tipologia = tipologia(p.tipologia(), errores);
    List<String> regiones = regiones(p.regiones(), errores);
    List<String> comunas = sinRepetidos("comunas", p.comunas(), errores);
    Set<String> pasActivos = pasActivos(p.pasActivos(), errores);

    Map<String, CampoSdiDTO> campos = new LinkedHashMap<>();
    // Códigos recibidos, aunque traigan errores: un obligatorio con un error propio (p. ej. PENDIENTE
    // sin fecha) no debe sumar además el error de "obligatorio ausente".
    Set<String> recibidos = new LinkedHashSet<>();
    for (CampoSdiDTO campo : p.campos() == null ? List.<CampoSdiDTO>of() : p.campos()) {
      if (campo == null || campo.codigo() == null) {
        errores.add(error("campos", "hay un campo sin código"));
        continue;
      }
      if (!recibidos.add(campo.codigo())) {
        errores.add(error(campo.codigo(), "está repetido"));
        continue;
      }
      CampoSdiDTO normalizado = campo(campo, pasActivos, errores);
      if (normalizado != null) campos.put(campo.codigo(), normalizado);
    }
    for (CatalogoSdi.Campo def : catalogo.campos()) {
      boolean aplica = def.pas() == null || pasActivos.contains(def.pas());
      if (def.obligatorio() && aplica && !recibidos.contains(def.codigo())) {
        errores.add(error(def.codigo(), "es obligatorio: debe venir DISPONIBLE o PENDIENTE"));
      }
    }
    if (!errores.isEmpty()) {
      throw new SolicitudInvalidaException("El proyecto no cumple el catálogo SDI.", errores);
    }
    return new ProyectoSdiDTO(
        p.proyectoId(),
        p.version(),
        p.motivoCambio(),
        p.creadoPor(),
        p.creadoEn(),
        p.nombre().trim(),
        p.tipoIngreso(),
        tipologia,
        regiones,
        comunas,
        List.copyOf(pasActivos),
        List.copyOf(campos.values()));
  }

  private CampoSdiDTO campo(
      CampoSdiDTO c, Set<String> pasActivos, List<Map<String, String>> errores) {
    String codigo = c.codigo();
    CatalogoSdi.Campo def = catalogo.campo(codigo);
    if (def == null) {
      errores.add(error(codigo, "no existe en el catálogo SDI"));
      return null;
    }
    if (def.pas() != null && !pasActivos.contains(def.pas())) {
      errores.add(error(codigo, "pertenece al PAS " + def.pas() + ", que no está en pasActivos"));
      return null;
    }
    String estado = c.estado();
    String valor = vacioANulo(c.valor());
    switch (estado == null ? "" : estado) {
      case "DISPONIBLE" -> {
        if (valor == null) {
          errores.add(error(codigo, "DISPONIBLE requiere un valor"));
          return null;
        }
        valor = valorSegunTipo(def, valor, errores);
        if (valor == null) return null;
        return new CampoSdiDTO(
            codigo, def.seccionDdp(), estado, valor, def.unidad(), null, null, c.observacion());
      }
      case "PENDIENTE" -> {
        boolean valido = true;
        if (vacioANulo(c.responsable()) == null) {
          errores.add(error(codigo, "Pendiente: indica el responsable"));
          valido = false;
        }
        if (c.fechaEntrega() == null) {
          errores.add(error(codigo, "Pendiente: indica la fecha de entrega"));
          valido = false;
        }
        if (!valido) return null;
        return new CampoSdiDTO(
            codigo,
            def.seccionDdp(),
            estado,
            null,
            def.unidad(),
            c.responsable().trim(),
            c.fechaEntrega(),
            c.observacion());
      }
      case "NO_APLICA" -> {
        if (def.obligatorio()) {
          errores.add(error(codigo, "es obligatorio y no admite NO_APLICA (sí admite PENDIENTE)"));
          return null;
        }
        return new CampoSdiDTO(
            codigo, def.seccionDdp(), estado, null, def.unidad(), null, null, c.observacion());
      }
      default -> {
        errores.add(error(codigo, "estado debe ser DISPONIBLE, PENDIENTE o NO_APLICA"));
        return null;
      }
    }
  }

  private String valorSegunTipo(CatalogoSdi.Campo def, String valor, List<Map<String, String>> errores) {
    String codigo = def.codigo();
    switch (def.tipo()) {
      case "numero" -> {
        String limpio = valor.replace(" ", "");
        String normalizado;
        if (NUMERO_CHILENO.matcher(limpio).matches()) {
          normalizado = limpio.replace(".", "").replace(',', '.');
        } else if (NUMERO.matcher(limpio).matches()) {
          normalizado = limpio.replace(',', '.');
        } else {
          errores.add(
              error(
                  codigo,
                  "no es un número válido; usa por ejemplo 85000000, 85.000.000, 1.250,5 o 1250.5"));
          return null;
        }
        return new BigDecimal(normalizado).toPlainString();
      }
      case "fecha" -> {
        try {
          return LocalDate.parse(valor).toString();
        } catch (DateTimeParseException e) {
          errores.add(error(codigo, "debe ser una fecha AAAA-MM-DD"));
          return null;
        }
      }
      case "archivo" -> {
        if (valor.contains("/") || valor.contains("\\") || valor.contains("..") || valor.length() > 255) {
          errores.add(error(codigo, "debe ser un nombre de archivo, sin rutas (máx. 255 caracteres)"));
          return null;
        }
        return valor;
      }
      default -> {
        int largo = valor.length();
        if (def.largoMin() != null && largo < def.largoMin()) {
          errores.add(error(codigo, "debe tener al menos " + def.largoMin() + " caracteres"));
          return null;
        }
        if (def.largoMax() != null && largo > def.largoMax()) {
          errores.add(error(codigo, "debe tener como máximo " + def.largoMax() + " caracteres"));
          return null;
        }
        return valor;
      }
    }
  }

  private static TipologiaDTO tipologia(TipologiaDTO t, List<Map<String, String>> errores) {
    String literal = t == null || t.literal() == null ? "" : t.literal().trim().toLowerCase(Locale.ROOT);
    if (!LITERAL.matcher(literal).matches()) {
      errores.add(error("tipologia.literal", "debe ser un literal del art. 3 del RSEIA (a a s, ej. \"b\")"));
      return t;
    }
    return new TipologiaDTO(literal, t.descripcion());
  }

  private static List<String> regiones(List<String> entrada, List<Map<String, String>> errores) {
    if (entrada == null || entrada.isEmpty()) {
      errores.add(error("regiones", "debe tener al menos una región"));
      return List.of();
    }
    Set<String> oficiales = new LinkedHashSet<>();
    for (String region : entrada) {
      var encontrada = RegionesChile.buscar(region);
      if (encontrada.isEmpty()) {
        errores.add(error("regiones", "región desconocida: " + region));
      } else if (!oficiales.add(encontrada.get().nombre())) {
        errores.add(error("regiones", "región repetida: " + region));
      }
    }
    return List.copyOf(oficiales);
  }

  private static List<String> sinRepetidos(
      String campo, List<String> entrada, List<Map<String, String>> errores) {
    if (entrada == null || entrada.isEmpty()) {
      errores.add(error(campo, "debe tener al menos un elemento"));
      return List.of();
    }
    Set<String> vistos = new LinkedHashSet<>();
    for (String valor : entrada) {
      if (valor == null || valor.isBlank()) {
        errores.add(error(campo, "tiene un elemento vacío"));
      } else if (!vistos.add(valor.trim())) {
        errores.add(error(campo, "elemento repetido: " + valor));
      }
    }
    return List.copyOf(vistos);
  }

  private Set<String> pasActivos(List<String> entrada, List<Map<String, String>> errores) {
    Set<String> activos = new LinkedHashSet<>();
    for (String pas : entrada == null ? List.<String>of() : entrada) {
      if (!catalogo.pas().contains(pas)) {
        errores.add(error("pasActivos", "PAS sin requisitos en el catálogo: " + pas));
      } else if (!activos.add(pas)) {
        errores.add(error("pasActivos", "PAS repetido: " + pas));
      }
    }
    return activos;
  }

  private static String vacioANulo(String texto) {
    return texto == null || texto.isBlank() ? null : texto.trim();
  }
}

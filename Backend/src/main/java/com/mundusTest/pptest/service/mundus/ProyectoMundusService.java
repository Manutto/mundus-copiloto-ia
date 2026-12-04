package com.mundusTest.pptest.service.mundus;

import static com.mundusTest.pptest.support.mundus.SolicitudInvalidaException.error;

import com.mundusTest.pptest.dto.mundus.CampoSdiDTO;
import com.mundusTest.pptest.dto.mundus.ProyectoResumenDTO;
import com.mundusTest.pptest.dto.mundus.ProyectoSdiDTO;
import com.mundusTest.pptest.dto.mundus.TipologiaDTO;
import com.mundusTest.pptest.dto.mundus.VersionResumenDTO;
import com.mundusTest.pptest.repository.mundus.ProyectoMundusRepositorio;
import com.mundusTest.pptest.support.mundus.CatalogoSdi;
import com.mundusTest.pptest.support.mundus.EntradaRechazadaException;
import com.mundusTest.pptest.support.mundus.SanitizadorEntrada;
import com.mundusTest.pptest.support.mundus.SolicitudInvalidaException;
import com.mundusTest.pptest.support.mundus.ValidadorProyectoSdi;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Proyecto Mundus versionado (B03). Cada creación o edición pasa todos los textos por el
 * SanitizadorEntrada (B04), valida contra el catálogo SDI y agrega una versión nueva; las anteriores
 * no se modifican (D5).
 */
@Service
public class ProyectoMundusService {
  public static final String CREACION = "CREACION";
  public static final String SIN_USUARIO = "sin_usuario";
  public static final Set<String> MOTIVOS_EDICION =
      Set.of("CAMBIO_PROYECTO", "ANTECEDENTES_FALTANTES", "REVISION_CLIENTE", "LEVANTAMIENTO_COMENTARIOS");
  private static final Logger log = LoggerFactory.getLogger(ProyectoMundusService.class);

  private final ProyectoMundusRepositorio repo;
  private final ValidadorProyectoSdi validador;
  private final SanitizadorEntrada sanitizador;
  private final CatalogoSdi catalogo;
  private final TransactionTemplate tx;

  public ProyectoMundusService(
      ProyectoMundusRepositorio repo,
      ValidadorProyectoSdi validador,
      SanitizadorEntrada sanitizador,
      CatalogoSdi catalogo,
      TransactionTemplate tx) {
    this.repo = repo;
    this.validador = validador;
    this.sanitizador = sanitizador;
    this.catalogo = catalogo;
    this.tx = tx;
  }

  /** Crea el proyecto con su versión 1 (motivo CREACION, D20). */
  public ProyectoSdiDTO crear(ProyectoSdiDTO entrada) {
    ProyectoSdiDTO limpio = sanitizar(entrada);
    ProyectoSdiDTO valido = validador.validar(limpio);
    String autor = autor(limpio.creadoPor());
    OffsetDateTime ahora = ahora();
    return tx.execute(
        estado -> {
          long id = repo.crear(valido, ahora);
          ProyectoSdiDTO v1 = valido.conMetadatos(id, 1, CREACION, autor, ahora);
          repo.insertarVersion(v1);
          return v1;
        });
  }

  /** Agrega la versión n+1 con uno de los 4 motivos de Mundus. */
  public ProyectoSdiDTO editar(long id, ProyectoSdiDTO entrada) {
    if (!repo.existe(id)) throw noEncontrado();
    String motivo = entrada.motivoCambio() == null ? null : entrada.motivoCambio().trim();
    if (motivo == null || !MOTIVOS_EDICION.contains(motivo)) { // Set.of rechaza contains(null)
      throw new SolicitudInvalidaException(
          "Toda edición requiere un motivo de cambio.",
          List.of(
              error(
                  "motivoCambio",
                  "debe ser uno de " + String.join(", ", MOTIVOS_EDICION.stream().sorted().toList()))));
    }
    ProyectoSdiDTO limpio = sanitizar(entrada);
    ProyectoSdiDTO valido = validador.validar(limpio);
    String autor = autor(limpio.creadoPor());
    OffsetDateTime ahora = ahora();
    return tx.execute(
        estado -> {
          int actual = repo.versionActualBloqueada(id).orElseThrow(ProyectoMundusService::noEncontrado);
          ProyectoSdiDTO nueva = valido.conMetadatos(id, actual + 1, motivo, autor, ahora);
          repo.insertarVersion(nueva);
          repo.actualizarCabecera(nueva);
          return nueva;
        });
  }

  public List<ProyectoResumenDTO> listar() {
    return repo.listar();
  }

  public ProyectoSdiDTO vigente(long id) {
    return repo.vigente(id).orElseThrow(ProyectoMundusService::noEncontrado);
  }

  public List<VersionResumenDTO> versiones(long id) {
    if (!repo.existe(id)) throw noEncontrado();
    return repo.versiones(id);
  }

  public ProyectoSdiDTO version(long id, int version) {
    return repo
        .version(id, version)
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Versión no encontrada."));
  }

  /** Total de textos rechazados por el sanitizador (métrica del informe). */
  public long totalRechazos() {
    return repo.contarRechazos();
  }

  /**
   * Pasa cada texto del proyecto por el sanitizador. Un rechazo se registra antes de la transacción
   * de escritura (para que la reversión no lo borre) y se propaga como 422.
   */
  private ProyectoSdiDTO sanitizar(ProyectoSdiDTO p) {
    try {
      TipologiaDTO tipologia =
          p.tipologia() == null
              ? null
              : new TipologiaDTO(
                  p.tipologia().literal(),
                  sanitizador.limpiar("tipologia.descripcion", p.tipologia().descripcion(), 500));
      List<CampoSdiDTO> campos = new ArrayList<>();
      for (CampoSdiDTO c : p.campos() == null ? List.<CampoSdiDTO>of() : p.campos()) {
        campos.add(c == null ? null : sanitizarCampo(c));
      }
      return new ProyectoSdiDTO(
          p.proyectoId(),
          p.version(),
          p.motivoCambio(),
          sanitizador.limpiar("creadoPor", p.creadoPor(), 100),
          p.creadoEn(),
          sanitizador.limpiar("nombre", p.nombre(), 300),
          p.tipoIngreso(),
          tipologia,
          lista("regiones", p.regiones()),
          lista("comunas", p.comunas()),
          p.pasActivos(),
          campos);
    } catch (EntradaRechazadaException ex) {
      repo.registrarRechazo(ex.campo(), ex.patron(), sha256(textoRechazado(p, ex.campo())));
      log.warn("Entrada rechazada por el sanitizador: campo={} patron={}", ex.campo(), ex.patron());
      throw ex;
    }
  }

  private CampoSdiDTO sanitizarCampo(CampoSdiDTO c) {
    CatalogoSdi.Campo def = c.codigo() == null ? null : catalogo.campo(c.codigo());
    int largoValor =
        def != null && def.largoMax() != null ? def.largoMax() : SanitizadorEntrada.LARGO_POR_DEFECTO;
    return new CampoSdiDTO(
        c.codigo(),
        c.seccionDdp(),
        c.estado(),
        sanitizador.limpiar(c.codigo(), c.valor(), largoValor),
        c.unidad(),
        sanitizador.limpiar(c.codigo() + ".responsable", c.responsable(), 200),
        c.fechaEntrega(),
        sanitizador.limpiar(c.codigo() + ".observacion", c.observacion()));
  }

  private List<String> lista(String campo, List<String> valores) {
    if (valores == null) return null;
    List<String> limpios = new ArrayList<>();
    for (String v : valores) limpios.add(sanitizador.limpiar(campo, v, 100));
    return limpios;
  }

  /** Texto original del campo rechazado; solo se usa para calcular su hash. */
  private static String textoRechazado(ProyectoSdiDTO p, String campo) {
    switch (campo) {
      case "nombre":
        return String.valueOf(p.nombre());
      case "creadoPor":
        return String.valueOf(p.creadoPor());
      case "tipologia.descripcion":
        return String.valueOf(p.tipologia().descripcion());
      case "regiones":
        return String.valueOf(p.regiones());
      case "comunas":
        return String.valueOf(p.comunas());
      default:
        int punto = campo.indexOf('.');
        String codigo = punto < 0 ? campo : campo.substring(0, punto);
        for (CampoSdiDTO c : p.campos()) {
          if (c == null || !codigo.equals(c.codigo())) continue;
          if (campo.endsWith(".responsable")) return String.valueOf(c.responsable());
          if (campo.endsWith(".observacion")) return String.valueOf(c.observacion());
          return String.valueOf(c.valor());
        }
        return "";
    }
  }

  private static String sha256(String texto) {
    try {
      byte[] hash = MessageDigest.getInstance("SHA-256").digest(texto.getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(hash);
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  private static String autor(String creadoPor) {
    return creadoPor == null || creadoPor.isBlank() ? SIN_USUARIO : creadoPor.trim();
  }

  /** Microsegundos: la misma precisión que TIMESTAMPTZ, para que la cabecera y el JSON coincidan. */
  private static OffsetDateTime ahora() {
    return OffsetDateTime.now().truncatedTo(ChronoUnit.MICROS);
  }

  private static ResponseStatusException noEncontrado() {
    return new ResponseStatusException(HttpStatus.NOT_FOUND, "Proyecto no encontrado.");
  }
}

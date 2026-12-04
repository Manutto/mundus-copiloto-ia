package com.mundusTest.pptest.repository.datos;

import com.mundusTest.pptest.dto.DocumentoDescargadoDTO;
import com.mundusTest.pptest.support.datos.DatosIntegridad;
import com.mundusTest.pptest.support.datos.ExpedienteParser;
import com.mundusTest.pptest.support.datos.GuiaPasSecciones;
import com.mundusTest.pptest.support.datos.PermisoExtractor;
import java.security.MessageDigest;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

@Repository
public class DatosRepositorio {
  private final JdbcTemplate jdbc;
  private final JsonMapper mapper;
  private final PermisoExtractor permisos;

  public DatosRepositorio(JdbcTemplate jdbc, JsonMapper mapper, PermisoExtractor permisos) {
    this.jdbc = jdbc;
    this.mapper = mapper;
    this.permisos = permisos;
  }

  public String json(Object obj) {
    return mapper.writeValueAsString(obj);
  }

  private List<Map<String, Object>> filas(String sql, Object... args) {
    List<Map<String, Object>> rows = jdbc.queryForList(sql, args);
    for (var row : rows)
      row.replaceAll(
          (k, v) ->
              v != null && v.getClass().getName().equals("org.postgresql.util.PGobject")
                  ? mapper.readValue(v.toString(), Object.class)
                  : v);
    return rows;
  }

  public static String hash(byte[] bytes) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  @Transactional
  @SuppressWarnings("unchecked")
  public String proyecto(Map<String, Object> project) {
    Map<String, Object> attrs = (Map<String, Object>) project.get("attributes");
    String id = String.valueOf(((Number) attrs.get("ID_EXPEDIENTE")).longValue());
    jdbc.update(
        """
INSERT INTO datos_proyecto(expediente_id,tipo,nombre,atributos,geometria,fuente_url)
VALUES(?,?,?,?::jsonb,?::jsonb,?) ON CONFLICT(expediente_id) DO UPDATE SET
tipo=excluded.tipo,nombre=excluded.nombre,atributos=excluded.atributos,geometria=excluded.geometria,
fuente_url=excluded.fuente_url,consultado_en=NOW()
""",
        id,
        project.get("tipo"),
        attrs.get("NOMBRE_PROYECTO"),
        json(attrs),
        json(project.get("geometry")),
        attrs.get("URL_EXPEDIENTE"));
    String data = json(project);
    jdbc.update(
        "INSERT INTO datos_proyecto_version(expediente_id,sha256,datos) VALUES(?,?,?::jsonb) ON"
            + " CONFLICT DO NOTHING",
        id,
        hash(data.getBytes(java.nio.charset.StandardCharsets.UTF_8)),
        data);
    return id;
  }

  public long documento(String project, ExpedienteParser.Enlace link) {
    Long id =
        jdbc.queryForObject(
            """
INSERT INTO datos_documento(expediente_id,url,titulo,tipo,metadatos,prioridad)
VALUES(?,?,?,?,?::jsonb,?) ON CONFLICT(expediente_id,url) DO UPDATE SET
titulo=CASE WHEN length(excluded.titulo)>length(datos_documento.titulo) THEN excluded.titulo ELSE datos_documento.titulo END,
tipo=excluded.tipo,metadatos=excluded.metadatos || datos_documento.metadatos || jsonb_build_object('indices_observados',
(SELECT COALESCE(jsonb_agg(DISTINCT x),'[]'::jsonb) FROM jsonb_array_elements(
 COALESCE(datos_documento.metadatos->'indices_observados','[]'::jsonb) || jsonb_build_array(datos_documento.metadatos->>'indice_url',excluded.metadatos->>'indice_url')) x WHERE x<>'null'::jsonb)),
prioridad=GREATEST(datos_documento.prioridad,excluded.prioridad) RETURNING id
""",
            Long.class,
            project,
            link.url(),
            link.titulo(),
            link.tipo(),
            json(link.metadatos()),
            link.prioridad());
    return Objects.requireNonNull(id);
  }

  @Transactional
  public long version(
      long document,
      DocumentoDescargadoDTO response,
      String texto,
      Map<String, Object> estructura) {
    Long id =
        jdbc.queryForObject(
            """
INSERT INTO datos_documento_version(documento_id,sha256,contenido,content_type,url_final,texto,estructura)
VALUES(?,?,?,?,?,?,?::jsonb) ON CONFLICT(documento_id,sha256) DO UPDATE SET url_final=excluded.url_final,
texto=COALESCE(datos_documento_version.texto,excluded.texto),estructura=COALESCE(datos_documento_version.estructura,excluded.estructura) RETURNING id
""",
            Long.class,
            document,
            hash(response.bytes()),
            response.bytes(),
            response.contentType(),
            response.url(),
            texto,
            estructura == null ? null : json(estructura));
    jdbc.update(
        "UPDATE datos_documento SET estado='DESCARGADO',mensaje=NULL,consultado_en=NOW() WHERE"
            + " id=?",
        document);
    return Objects.requireNonNull(id);
  }

  public List<Map<String, Object>> pendientes(String project, int limit) {
    return pendientes(project, limit, "TODAS");
  }

  public List<Map<String, Object>> pendientes(String project, int limit, String fuente) {
    return jdbc.queryForList(
        "SELECT id,url,titulo,tipo FROM datos_documento d WHERE expediente_id=? AND estado IN"
            + " ('PENDIENTE','ERROR','ESPERANDO_FUENTE') AND NOT EXISTS(SELECT 1 FROM"
            + " datos_fuente_espera f WHERE d.url LIKE 'https://' || f.host || '/%' AND"
            + " f.reintentar_desde>NOW()) AND (?='TODAS' OR (?='SNIFA' AND url LIKE"
            + " 'https://snifa.sma.gob.cl/%') OR (?='SEIA' AND url NOT LIKE"
            + " 'https://snifa.sma.gob.cl/%')) ORDER BY CASE WHEN estado='PENDIENTE' THEN 0 ELSE 1"
            + " END,prioridad DESC,id LIMIT ?",
        project, fuente, fuente, fuente, limit);
  }

  @Transactional
  @SuppressWarnings("unchecked")
  public Map<String, Object> guardarPreparacion(
      String type,
      String origen,
      byte[] original,
      Map<String, Object> params,
      Map<String, Object> result) {
    DatosIntegridad.verificar(result);
    String param = json(params), algorithm = String.valueOf(result.get("algoritmo"));
    if (!hash(original).equals(result.get("sha256_pdf")))
      throw new IllegalStateException("El preparador devolvió un hash diferente al PDF original.");
    Long id =
        jdbc.queryForObject(
            """
INSERT INTO datos_preparacion(origen_tipo,origen_id,sha256_original,algoritmo,parametros,parametros_sha256,resultado)
VALUES(?,?,?,?,?::jsonb,?,?::jsonb) ON CONFLICT(origen_tipo,origen_id,sha256_original,algoritmo,parametros_sha256)
DO UPDATE SET origen_id=excluded.origen_id RETURNING id
""",
            Long.class,
            type,
            origen,
            hash(original),
            algorithm,
            param,
            hash(param.getBytes(java.nio.charset.StandardCharsets.UTF_8)),
            json(result));
    Map<String, Object> stored = preparacion(Objects.requireNonNull(id));
    if (type.equals("EXPEDIENTE"))
      for (var page : (List<Map<String, Object>>) stored.get("paginas")) {
        int number = ((Number) page.get("pagina_pdf")).intValue();
        for (var block : (List<Map<String, Object>>) page.get("bloques"))
          for (var mention : permisos.extraer((String) block.get("texto")))
            evidencia(
                Long.parseLong(origen),
                number,
                "prep:" + id + ":" + block.get("id"),
                mention,
                "MENCION_EN_" + page.get("metodo"));
      }
    return Map.of(
        "preparacion_id", id, "resumen", stored.get("resumen"), "estado", "PENDIENTE_REVISION");
  }

  public Map<String, Object> cache(
      String type, String origen, Map<String, Object> params, String algoritmo) {
    var r =
        jdbc.queryForList(
            "SELECT id FROM datos_preparacion WHERE origen_tipo=? AND origen_id=? AND"
                + " parametros_sha256=? AND algoritmo=? ORDER BY id DESC LIMIT 1",
            type,
            origen,
            hash(json(params).getBytes(java.nio.charset.StandardCharsets.UTF_8)),
            algoritmo);
    return r.isEmpty()
        ? null
        : Map.of("preparacion_id", r.get(0).get("id"), "estado", "REUTILIZADA");
  }

  public void evidencia(
      long version, int page, String block, PermisoExtractor.Mencion mention, String type) {
    jdbc.update(
        """
INSERT INTO datos_permiso_evidencia(version_id,pagina,bloque_id,articulo,reglamento,tipo_evidencia,cita,offset_inicio,offset_fin,sha256_cita)
VALUES(?,?,?,?,?,?,?,?,?,?) ON CONFLICT DO NOTHING
""",
        version,
        page,
        block,
        mention.articulo(),
        mention.reglamento(),
        type,
        mention.cita(),
        mention.inicio(),
        mention.fin(),
        hash(mention.cita().getBytes(java.nio.charset.StandardCharsets.UTF_8)));
  }

  public List<Map<String, Object>> proyectos() {
    return filas(
        """
SELECT p.expediente_id,p.tipo,p.nombre,p.atributos,p.geometria,p.fuente_url,p.consultado_en,
(SELECT count(*) FROM datos_documento d WHERE d.expediente_id=p.expediente_id) AS documentos,
(SELECT count(*) FROM datos_documento d WHERE d.expediente_id=p.expediente_id AND d.estado='PENDIENTE') AS pendientes,
(SELECT count(*) FROM datos_permiso_evidencia e JOIN datos_documento_version v ON v.id=e.version_id JOIN datos_documento d ON d.id=v.documento_id WHERE d.expediente_id=p.expediente_id) AS menciones_pas
FROM datos_proyecto p ORDER BY p.nombre
""");
  }

  public List<Map<String, Object>> documentos(String project) {
    return filas(
        """
SELECT d.id,d.url,d.titulo,d.tipo,d.metadatos,d.estado,d.mensaje,v.id AS version_id,
CASE WHEN v.id IS NULL THEN 'SIN_DESCARGAR' WHEN position(convert_to('%PDF-','UTF8') in v.cabecera)>0 THEN 'PDF'
     WHEN v.html THEN 'HTML' ELSE 'OTRO' END AS formato
FROM datos_documento d LEFT JOIN LATERAL (SELECT id,substring(contenido from 1 for 1024) AS cabecera,
     texto IS NOT NULL AS html FROM datos_documento_version WHERE documento_id=d.id ORDER BY id DESC LIMIT 1) v ON true
WHERE expediente_id=? ORDER BY prioridad DESC,d.id
""",
        project);
  }

  public List<Map<String, Object>> permisos(String project) {
    return filas(
        """
SELECT e.*,d.titulo,d.url,d.tipo AS tipo_documento,v.sha256 AS sha256_documento
FROM datos_permiso_evidencia e JOIN datos_documento_version v ON v.id=e.version_id
JOIN datos_documento d ON d.id=v.documento_id WHERE d.expediente_id=? ORDER BY d.id,e.pagina,e.offset_inicio
""",
        project);
  }

  public List<Map<String, Object>> preparaciones() {
    return filas(
        "SELECT"
            + " id,origen_tipo,origen_id,sha256_original,algoritmo,estado,parametros,resultado->'resumen'"
            + " AS resumen,creado_en FROM datos_preparacion ORDER BY id DESC LIMIT 100");
  }

  public Map<String, Object> preparacion(long id) {
    return jdbc.queryForObject(
        "SELECT resultado::text FROM datos_preparacion WHERE id=?",
        (rs, n) -> mapper.readValue(rs.getString(1), Map.class),
        id);
  }

  public Map<String, Object> resumen() {
    return Map.of(
        "proyectos",
        jdbc.queryForObject("SELECT count(*) FROM datos_proyecto", Long.class),
        "documentos",
        jdbc.queryForObject("SELECT count(*) FROM datos_documento", Long.class),
        "descargados",
        jdbc.queryForObject(
            "SELECT count(*) FROM datos_documento WHERE estado='DESCARGADO'", Long.class),
        "pendientes",
        jdbc.queryForObject(
            "SELECT count(*) FROM datos_documento WHERE estado='PENDIENTE'", Long.class),
        "errores",
        jdbc.queryForObject(
            "SELECT count(*) FROM datos_documento WHERE estado='ERROR'", Long.class),
        "esperando_fuente",
        jdbc.queryForObject(
            "SELECT count(*) FROM datos_documento WHERE estado='ESPERANDO_FUENTE'", Long.class),
        "pendientes_formato",
        jdbc.queryForObject(
            "SELECT count(*) FROM datos_documento WHERE estado='PENDIENTE_FORMATO'", Long.class),
        "preparaciones",
        jdbc.queryForObject("SELECT count(*) FROM datos_preparacion", Long.class),
        "menciones_pas",
        jdbc.queryForObject("SELECT count(*) FROM datos_permiso_evidencia", Long.class),
        "llm_conectada",
        false);
  }

  public void excluirNavegacion() {
    jdbc.update(
        "UPDATE datos_documento SET estado='EXCLUIDO_NAVEGACION',mensaje='Enlace general del"
            + " portal; no pertenece al expediente ni se exporta como contexto.' WHERE url LIKE"
            + " 'https://snifa.sma.gob.cl/%' AND url !~*"
            + " '^https://snifa[.]sma[.]gob[.]cl/((UnidadFiscalizable|Instrumento|Fiscalizacion|Sancionatorio)/Ficha/[0-9]+|General/Descargar/[0-9]+)([?].*)?$'");
  }

  public Map<String, Object> ultimaVersionDocumento(long documento) {
    return jdbc.queryForMap(
        "SELECT id,sha256,url_final FROM datos_documento_version WHERE documento_id=? ORDER BY id"
            + " DESC LIMIT 1",
        documento);
  }

  public List<Map<String, Object>> paginasRca(String version, String algoritmo) {
    return filas(
        """
SELECT DISTINCT ON ((p->>'pagina_pdf')::int) p AS pagina,d.id AS preparacion_id
FROM datos_preparacion d CROSS JOIN LATERAL jsonb_array_elements(d.resultado->'paginas') p
WHERE origen_tipo='EXPEDIENTE' AND origen_id=? AND algoritmo=? AND (parametros->>'ocr')::boolean
ORDER BY (p->>'pagina_pdf')::int,d.id DESC
""",
        version,
        algoritmo);
  }

  public Integer totalPaginasPreparadas(String version, String algoritmo) {
    return jdbc.queryForObject(
        "SELECT (resultado->>'total_paginas_pdf')::int FROM datos_preparacion WHERE"
            + " origen_tipo='EXPEDIENTE' AND origen_id=? AND algoritmo=? ORDER BY id DESC LIMIT 1",
        Integer.class,
        version,
        algoritmo);
  }

  public Long guardarExtraccionRca(
      String proyecto, long version, String algoritmo, String huella, String datos) {
    return jdbc.queryForObject(
        "INSERT INTO"
            + " datos_rca_extraccion(expediente_id,version_id,algoritmo,sha256_resultado,datos)"
            + " VALUES(?,?,?,?,?::jsonb) ON CONFLICT(version_id,algoritmo,sha256_resultado) DO"
            + " UPDATE SET version_id=excluded.version_id RETURNING id",
        Long.class,
        proyecto,
        version,
        algoritmo,
        huella,
        datos);
  }

  public int resultadoParcialTarea(String resultado, long id) {
    return jdbc.update("UPDATE datos_tarea SET resultado=?::jsonb WHERE id=?", resultado, id);
  }

  public List<Map<String, Object>> listarExtraccionesRca() {
    return filas(
        "SELECT id,expediente_id,version_id,creado_en,datos->>'nombre_proyecto' AS"
            + " nombre,datos->'cobertura' AS cobertura FROM datos_rca_extraccion e WHERE id=(SELECT"
            + " max(x.id) FROM datos_rca_extraccion x WHERE x.version_id=e.version_id) ORDER BY id"
            + " DESC LIMIT 100");
  }

  public List<Map<String, Object>> extraccionRca(long id) {
    return filas("SELECT id,datos,sha256_resultado FROM datos_rca_extraccion WHERE id=?", id);
  }

  public String huellaVersionDocumento(Object version, Object documento) {
    return jdbc.queryForObject(
        "SELECT sha256 FROM datos_documento_version WHERE id=? AND documento_id=?",
        String.class,
        version,
        documento);
  }

  public int interrumpirTareas() {
    return jdbc.update(
        "UPDATE datos_tarea SET estado='INTERRUMPIDA',mensaje='El servicio se reinició. Reanuda la"
            + " operación; los originales y resultados terminados se"
            + " conservan.',finalizada_en=NOW() WHERE estado IN ('EN_COLA','EN_PROCESO')");
  }

  public int recuperarEsperas() {
    return jdbc.update(
        "INSERT INTO datos_fuente_espera(host,reintentar_desde,motivo) SELECT DISTINCT"
            + " split_part(substring(url from 9),'/',1),NOW()+interval '15 minutes','429 previo sin"
            + " Retry-After guardado; espera local de 15 minutos' FROM datos_documento WHERE"
            + " estado='ERROR' AND mensaje LIKE '%HTTP 429%' ON CONFLICT(host) DO UPDATE SET"
            + " reintentar_desde=GREATEST(datos_fuente_espera.reintentar_desde,excluded.reintentar_desde)");
  }

  public int recuperarDocumentosLimitados() {
    return jdbc.update(
        "UPDATE datos_documento SET estado='ESPERANDO_FUENTE' WHERE estado='ERROR' AND mensaje LIKE"
            + " '%HTTP 429%'");
  }

  public Long crearTarea(String tipo, String parametros) {
    return jdbc.queryForObject(
        "INSERT INTO datos_tarea(tipo,parametros) VALUES(?,?::jsonb) RETURNING id",
        Long.class,
        tipo,
        parametros);
  }

  public int terminarTarea(String estado, String resultado, long id) {
    return jdbc.update(
        "UPDATE datos_tarea SET estado=?,resultado=?::jsonb,mensaje='Terminada; consulta cobertura"
            + " y alertas',finalizada_en=NOW() WHERE id=?",
        estado,
        resultado,
        id);
  }

  public int fallarTarea(String mensaje, long id) {
    return jdbc.update(
        "UPDATE datos_tarea SET estado='ERROR',mensaje=?,finalizada_en=NOW() WHERE id=?",
        mensaje,
        id);
  }

  public int avanceTarea(String mensaje, long id) {
    return jdbc.update(
        "UPDATE datos_tarea SET estado='EN_PROCESO',mensaje=? WHERE id=?", mensaje, id);
  }

  public List<Map<String, Object>> listarTareas() {
    return filas("SELECT * FROM datos_tarea ORDER BY id DESC LIMIT 30");
  }

  public List<Map<String, Object>> obtenerTarea(long id) {
    return filas("SELECT * FROM datos_tarea WHERE id=?", id);
  }

  public Map<String, Object> originalGuia(String tipo, int id) {
    return jdbc.queryForMap(
        "SELECT id,pdf_original FROM sea_pdf_version WHERE tipo_documento=? AND id_documento=? AND"
            + " es_actual",
        tipo,
        id);
  }

  public Map<String, Object> originalDocumento(long documento) {
    return jdbc.queryForMap(
        "SELECT id,contenido FROM datos_documento_version WHERE documento_id=? ORDER BY id DESC"
            + " LIMIT 1",
        documento);
  }

  public List<int[]> rangosPreparados(String version, String algoritmo) {
    return jdbc.query(
        "SELECT (resultado->>'desde')::int,(resultado->>'hasta')::int FROM datos_preparacion WHERE"
            + " origen_tipo='EXPEDIENTE' AND origen_id=? AND algoritmo=? AND"
            + " (parametros->>'ocr')::boolean ORDER BY id",
        (rs, n) -> new int[] {rs.getInt(1), rs.getInt(2)},
        version,
        algoritmo);
  }

  public List<Map<String, Object>> catalogoGuiasPreparadas() {
    return filas(
        """
SELECT d.tipo_documento,d.id_documento,d.nombre,d.vigencia,d.anio_publicacion,d.datos_json,
v.id AS version_id,v.sha256_pdf,v.url_pdf,v.numero_paginas AS total_paginas_pdf FROM sea_documento d JOIN sea_pdf_version v
ON v.tipo_documento=d.tipo_documento AND v.id_documento=d.id_documento AND v.es_actual
WHERE d.presente_en_indice ORDER BY d.tipo_documento,d.id_documento
""");
  }

  public List<GuiaPasSecciones.Pagina> paginasGuia(long version) {
    return jdbc.query(
        "SELECT pagina,texto_limpio,alertas::text FROM sea_pagina_preparada WHERE version_id=?"
            + " ORDER BY pagina",
        (rs, n) ->
            new GuiaPasSecciones.Pagina(
                rs.getInt(1), rs.getString(2), mapper.readValue(rs.getString(3), List.class)),
        version);
  }

  public int guardarGuiaPas(long version, String algoritmo, String huella, String datos) {
    return jdbc.update(
        "INSERT INTO datos_guia_pas(version_id,algoritmo,sha256_resultado,datos)"
            + " VALUES(?,?,?,?::jsonb) ON CONFLICT DO NOTHING",
        version,
        algoritmo,
        huella,
        datos);
  }

  public int guardarMatriz(String proyecto, String algoritmo, String huella, String datos) {
    return jdbc.update(
        "INSERT INTO datos_matriz_proyecto(expediente_id,algoritmo,sha256_resultado,datos)"
            + " VALUES(?,?,?,?::jsonb) ON CONFLICT DO NOTHING",
        proyecto,
        algoritmo,
        huella,
        datos);
  }

  public List<Map<String, Object>> guiasPas(String algoritmo) {
    return filas(
        """
SELECT DISTINCT ON (g.version_id) g.id,g.version_id,g.datos->>'articulo' AS articulo,
g.datos->>'nombre' AS nombre,g.datos->>'vigencia' AS vigencia,jsonb_array_length(g.datos->'secciones') AS secciones
FROM datos_guia_pas g JOIN sea_pdf_version v ON v.id=g.version_id
JOIN sea_documento d ON d.tipo_documento=v.tipo_documento AND d.id_documento=v.id_documento
WHERE g.algoritmo=? AND v.es_actual AND d.presente_en_indice ORDER BY g.version_id,g.id DESC
""",
        algoritmo);
  }

  public List<Map<String, Object>> guiaPas(long id) {
    return filas("SELECT datos,sha256_resultado FROM datos_guia_pas WHERE id=?", id);
  }

  public List<GuiaPasSecciones.Pagina> paginasGuiaSinAlertas(long version) {
    return jdbc.query(
        "SELECT pagina,texto_limpio,alertas::text FROM sea_pagina_preparada WHERE version_id=?"
            + " ORDER BY pagina",
        (rs, n) -> new GuiaPasSecciones.Pagina(rs.getInt(1), rs.getString(2), List.of()),
        version);
  }

  public List<Map<String, Object>> ultimaMatriz(String proyecto, String algoritmo) {
    return filas(
        "SELECT id,creado_en,datos,sha256_resultado FROM datos_matriz_proyecto WHERE"
            + " expediente_id=? AND algoritmo=? ORDER BY id DESC LIMIT 1",
        proyecto,
        algoritmo);
  }

  public List<Map<String, Object>> fichaMatriz(String proyecto) {
    return filas(
        "SELECT expediente_id,nombre,atributos,geometria,consultado_en FROM datos_proyecto WHERE"
            + " expediente_id=?",
        proyecto);
  }

  public List<Map<String, Object>> metadatosVersion(Object version) {
    return filas(
        "SELECT d.metadatos FROM datos_documento d JOIN datos_documento_version v ON"
            + " v.documento_id=d.id WHERE v.id=?",
        version);
  }

  public List<Map<String, Object>> coberturaDocumentos(String proyecto) {
    return filas(
        "SELECT estado,count(*) AS cantidad FROM datos_documento WHERE expediente_id=? GROUP BY"
            + " estado ORDER BY estado",
        proyecto);
  }

  public String textoVersion(Object version) {
    return jdbc.queryForObject(
        "SELECT texto FROM datos_documento_version WHERE id=?", String.class, version);
  }

  public List<Map<String, Object>> origenPreparacion(long id) {
    return filas("SELECT origen_tipo,origen_id,resultado FROM datos_preparacion WHERE id=?", id);
  }

  public List<Map<String, Object>> estadoVersionesProyecto(String proyecto) {
    return filas(
        "SELECT d.id,d.estado,(SELECT max(v.id) FROM datos_documento_version v WHERE"
            + " v.documento_id=d.id) AS ultima_version FROM datos_documento d WHERE"
            + " d.expediente_id=? ORDER BY d.id",
        proyecto);
  }

  public List<Map<String, Object>> atributosProyecto(String proyecto) {
    return filas("SELECT atributos,geometria FROM datos_proyecto WHERE expediente_id=?", proyecto);
  }

  public int mensajeDocumento(String mensaje, long documento) {
    return jdbc.update("UPDATE datos_documento SET mensaje=? WHERE id=?", mensaje, documento);
  }

  public int marcarFormatoPendiente(long documento) {
    return jdbc.update(
        "UPDATE datos_documento SET estado='PENDIENTE_FORMATO',mensaje='Original conservado;"
            + " formato sin extracción estructurada. No está listo para ingesta.' WHERE id=?",
        documento);
  }

  public int marcarEsperaDocumento(String mensaje, long documento) {
    return jdbc.update(
        "UPDATE datos_documento SET estado='ESPERANDO_FUENTE',mensaje=? WHERE id=?",
        mensaje,
        documento);
  }

  public int registrarErrorDocumento(String mensaje, long documento) {
    return jdbc.update(
        "UPDATE datos_documento SET estado=CASE WHEN EXISTS(SELECT 1 FROM datos_documento_version v"
            + " WHERE v.documento_id=datos_documento.id) THEN estado ELSE 'ERROR' END,mensaje=?"
            + " WHERE id=?",
        mensaje,
        documento);
  }

  public List<Map<String, Object>> originalesRevisables() {
    return jdbc.queryForList(
        "SELECT"
            + " v.id,v.documento_id,v.contenido,v.content_type,v.url_final,d.expediente_id,d.metadatos::text"
            + " FROM datos_documento_version v JOIN datos_documento d ON d.id=v.documento_id WHERE"
            + " (d.estado='PENDIENTE_FORMATO' AND v.estructura IS NULL) OR (d.estado='DESCARGADO'"
            + " AND v.estructura IS NOT NULL) ORDER BY v.id LIMIT 100");
  }

  public List<Map<String, Object>> metadatosDocumento(long documento) {
    return filas("SELECT metadatos FROM datos_documento WHERE id=?", documento);
  }

  public List<Map<String, Object>> fichaCompleta(String proyecto) {
    return filas("SELECT * FROM datos_proyecto WHERE expediente_id=?", proyecto);
  }

  public List<Map<String, Object>> versionesFicha(String proyecto) {
    return filas(
        "SELECT id,sha256,datos,observado_en FROM datos_proyecto_version WHERE expediente_id=?"
            + " ORDER BY id",
        proyecto);
  }

  public List<Map<String, Object>> documentosExcluidos(String proyecto) {
    return filas(
        "SELECT id,url,mensaje FROM datos_documento WHERE expediente_id=? AND"
            + " estado='EXCLUIDO_NAVEGACION'",
        proyecto);
  }

  public List<Map<String, Object>> versionesExportables(String proyecto) {
    return filas(
        """
        SELECT v.id,v.documento_id,v.sha256,v.content_type,v.url_final,v.descargado_en,
        octet_length(v.contenido) AS bytes,v.texto,v.estructura,
        '/api/datos/documentos/'||v.documento_id||'/original?version='||v.id AS descarga_original
        FROM datos_documento_version v JOIN datos_documento d ON d.id=v.documento_id
        WHERE d.expediente_id=? AND d.estado<>'EXCLUIDO_NAVEGACION' ORDER BY v.id
        """,
        proyecto);
  }

  public List<Map<String, Object>> preparacionesExportables(String proyecto) {
    return filas(
        """
SELECT p.id,p.origen_id AS version_documento_id,p.sha256_original,p.algoritmo,p.parametros,p.estado,p.resultado
FROM datos_preparacion p JOIN datos_documento_version v ON p.origen_id=v.id::text
JOIN datos_documento d ON d.id=v.documento_id WHERE p.origen_tipo='EXPEDIENTE' AND d.expediente_id=? ORDER BY p.id
""",
        proyecto);
  }

  public List<Map<String, Object>> estadosDocumentos(String proyecto) {
    return filas(
        "SELECT estado,count(*) AS cantidad FROM datos_documento WHERE expediente_id=? GROUP BY"
            + " estado",
        proyecto);
  }

  public List<Map<String, Object>> fichaCorpus(String proyecto) {
    return filas(
        "SELECT expediente_id,nombre,atributos,geometria FROM datos_proyecto WHERE expediente_id=?",
        proyecto);
  }

  public List<Map<String, Object>> versionesCorpus(String proyecto) {
    return filas(
        """
SELECT v.id AS version_id,d.id AS documento_id,d.titulo,d.tipo,d.estado,d.url,d.metadatos,
v.sha256,v.url_final,v.content_type,v.descargado_en,octet_length(v.contenido) AS bytes,
position(convert_to('%PDF-','UTF8') in substring(v.contenido from 1 for 1024))>0 AS es_pdf,
v.id=(SELECT max(v2.id) FROM datos_documento_version v2 WHERE v2.documento_id=d.id) AS version_actual
FROM datos_documento_version v JOIN datos_documento d ON d.id=v.documento_id
WHERE d.expediente_id=? AND d.estado<>'EXCLUIDO_NAVEGACION' ORDER BY d.id,v.id
""",
        proyecto);
  }

  public List<Map<String, Object>> fuentesEnEspera() {
    return filas(
        "SELECT host,reintentar_desde,motivo,reintentar_desde>NOW() AS en_espera FROM"
            + " datos_fuente_espera ORDER BY host");
  }

  public Boolean existeProyecto(String proyecto) {
    return jdbc.queryForObject(
        "SELECT EXISTS(SELECT 1 FROM datos_proyecto WHERE expediente_id=?)",
        Boolean.class,
        proyecto);
  }

  public List<Map<String, Object>> procedenciaPreparacion(long id) {
    return filas(
        "SELECT id,origen_tipo,origen_id,sha256_original,parametros,estado,creado_en FROM"
            + " datos_preparacion WHERE id=?",
        id);
  }

  public List<Map<String, Object>> ultimaVersionOriginal(long documento) {
    return jdbc.queryForList(
        "SELECT id,contenido,content_type,sha256 FROM datos_documento_version WHERE documento_id=?"
            + " ORDER BY id DESC LIMIT 1",
        documento);
  }

  public List<Map<String, Object>> versionOriginal(long documento, Long version) {
    return jdbc.queryForList(
        "SELECT id,contenido,content_type,sha256 FROM datos_documento_version WHERE documento_id=?"
            + " AND id=?",
        documento,
        version);
  }

  public List<Map<String, Object>> preparacionesCorpus(String proyecto) {
    return filas(
        """
SELECT p.id,p.origen_id,p.resultado::text FROM datos_preparacion p
JOIN datos_documento_version v ON v.id::text=p.origen_id JOIN datos_documento d ON d.id=v.documento_id
WHERE p.origen_tipo='EXPEDIENTE' AND d.expediente_id=? AND d.estado<>'EXCLUIDO_NAVEGACION' ORDER BY p.id DESC
""",
        proyecto);
  }

  public List<Map<String, Object>> textosHtmlCorpus(String proyecto) {
    return filas(
        """
SELECT v.id,v.texto FROM datos_documento_version v JOIN datos_documento d ON d.id=v.documento_id
WHERE d.expediente_id=? AND d.estado<>'EXCLUIDO_NAVEGACION' AND v.texto IS NOT NULL ORDER BY d.id,v.id
""",
        proyecto);
  }

  public List<Map<String, Object>> esperaFuente(String host) {
    return jdbc.queryForList(
        "SELECT reintentar_desde FROM datos_fuente_espera WHERE host=? AND reintentar_desde>NOW()",
        host);
  }

  public void registrarEsperaFuente(String host, java.sql.Timestamp hasta) {
    jdbc.update(
        "INSERT INTO datos_fuente_espera(host,reintentar_desde,motivo) VALUES(?,?,'HTTP 429;"
            + " respetar Retry-After o espera local de 5 minutos') ON CONFLICT(host) DO UPDATE SET"
            + " reintentar_desde=GREATEST(datos_fuente_espera.reintentar_desde,excluded.reintentar_desde),motivo=excluded.motivo,actualizado_en=NOW()",
        host,
        hasta);
  }
}

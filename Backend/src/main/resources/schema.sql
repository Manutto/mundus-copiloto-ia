-- Catálogo actual del SEA. Las claves se repiten en ambas hojas, por eso PK compuesta.
CREATE TABLE IF NOT EXISTS sea_documento (
    tipo_documento VARCHAR(12) NOT NULL,
    id_documento INTEGER NOT NULL,
    nombre TEXT NOT NULL,
    vigencia TEXT,
    anio_publicacion INTEGER,
    datos_json JSONB NOT NULL,
    sha256_registro CHAR(64) NOT NULL,
    presente_en_indice BOOLEAN NOT NULL DEFAULT TRUE,
    creado_en TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    actualizado_en TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    revisado_en TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (tipo_documento, id_documento)
);
CREATE INDEX IF NOT EXISTS sea_documento_vigencia_idx ON sea_documento(vigencia);
CREATE INDEX IF NOT EXISTS sea_documento_tipo_idx ON sea_documento(tipo_documento);
CREATE INDEX IF NOT EXISTS sea_documento_json_gin_idx ON sea_documento USING GIN(datos_json);

CREATE TABLE IF NOT EXISTS sea_sincronizacion (
    id BIGSERIAL PRIMARY KEY,
    iniciada_en TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    finalizada_en TIMESTAMPTZ,
    estado VARCHAR(15) NOT NULL DEFAULT 'EN_PROCESO',
    url_pagina TEXT,
    url_excel TEXT,
    sha256_excel CHAR(64),
    total INTEGER NOT NULL DEFAULT 0,
    nuevos INTEGER NOT NULL DEFAULT 0,
    actualizados INTEGER NOT NULL DEFAULT 0,
    sin_cambios INTEGER NOT NULL DEFAULT 0,
    ausentes INTEGER NOT NULL DEFAULT 0,
    mensaje TEXT
);
CREATE INDEX IF NOT EXISTS sea_sincronizacion_inicio_idx ON sea_sincronizacion(iniciada_en DESC);

-- Versiones físicas de los PDF oficiales. No modifica ni borra el catálogo existente.
-- La versión anterior permanece al incorporarse una nueva.
CREATE TABLE IF NOT EXISTS sea_pdf_version (
    id BIGSERIAL PRIMARY KEY,
    tipo_documento VARCHAR(12) NOT NULL,
    id_documento INTEGER NOT NULL,
    url_pdf TEXT NOT NULL,
    sha256_pdf CHAR(64) NOT NULL,
    pdf_original BYTEA NOT NULL,
    bytes_pdf BIGINT NOT NULL,
    numero_paginas INTEGER NOT NULL,
    paginas_sin_texto INTEGER NOT NULL,
    caracteres BIGINT NOT NULL,
    datos_json JSONB NOT NULL,
    es_actual BOOLEAN NOT NULL DEFAULT TRUE,
    procesado_en TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    verificado_en TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (tipo_documento, id_documento, sha256_pdf),
    FOREIGN KEY (tipo_documento, id_documento)
        REFERENCES sea_documento (tipo_documento, id_documento)
);
CREATE UNIQUE INDEX IF NOT EXISTS sea_pdf_actual_unica_idx
    ON sea_pdf_version(tipo_documento, id_documento) WHERE es_actual;
CREATE INDEX IF NOT EXISTS sea_pdf_documento_idx
    ON sea_pdf_version(tipo_documento, id_documento, procesado_en DESC);

-- Ejecuciones independientes de ingesta de los PDF del índice.
-- No elimina contenido existente y permite reanudar un lote nuevo tras errores.
CREATE TABLE IF NOT EXISTS sea_pdf_lote (
    id BIGSERIAL PRIMARY KEY,
    modo VARCHAR(20) NOT NULL,
    estado VARCHAR(30) NOT NULL DEFAULT 'EN_PROCESO',
    iniciado_en TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    finalizado_en TIMESTAMPTZ,
    total INTEGER NOT NULL DEFAULT 0,
    procesados INTEGER NOT NULL DEFAULT 0,
    nuevas INTEGER NOT NULL DEFAULT 0,
    reutilizadas INTEGER NOT NULL DEFAULT 0,
    sin_cambios INTEGER NOT NULL DEFAULT 0,
    ya_procesados INTEGER NOT NULL DEFAULT 0,
    sin_pdf INTEGER NOT NULL DEFAULT 0,
    errores INTEGER NOT NULL DEFAULT 0,
    mensaje TEXT
);
CREATE INDEX IF NOT EXISTS sea_pdf_lote_inicio_idx ON sea_pdf_lote(iniciado_en DESC);

CREATE TABLE IF NOT EXISTS sea_pdf_lote_detalle (
    lote_id BIGINT NOT NULL REFERENCES sea_pdf_lote(id) ON DELETE CASCADE,
    tipo_documento VARCHAR(12) NOT NULL,
    id_documento INTEGER NOT NULL,
    estado VARCHAR(32) NOT NULL DEFAULT 'PENDIENTE',
    mensaje TEXT,
    version_id BIGINT,
    terminado_en TIMESTAMPTZ,
    PRIMARY KEY (lote_id, tipo_documento, id_documento),
    FOREIGN KEY (tipo_documento, id_documento)
        REFERENCES sea_documento (tipo_documento, id_documento)
);
CREATE INDEX IF NOT EXISTS sea_pdf_lote_detalle_estado_idx
    ON sea_pdf_lote_detalle(lote_id, estado);

-- Preparación reproducible para la futura etapa RAG: NUNCA reemplaza datos_json ni PDF.
-- Reprocesar una versión sólo sustituye sus propias páginas/fragmentos preparados.
CREATE TABLE IF NOT EXISTS sea_preparacion_version (
    version_id BIGINT PRIMARY KEY REFERENCES sea_pdf_version(id) ON DELETE CASCADE,
    algoritmo VARCHAR(100) NOT NULL,
    estado VARCHAR(24) NOT NULL,
    total_paginas INTEGER NOT NULL DEFAULT 0,
    paginas_sin_texto INTEGER NOT NULL DEFAULT 0,
    paginas_texto_escaso INTEGER NOT NULL DEFAULT 0,
    paginas_alertas INTEGER NOT NULL DEFAULT 0,
    caracteres_limpios BIGINT NOT NULL DEFAULT 0,
    total_fragmentos INTEGER NOT NULL DEFAULT 0,
    procesado_en TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    mensaje TEXT
);
CREATE TABLE IF NOT EXISTS sea_pagina_preparada (
    version_id BIGINT NOT NULL REFERENCES sea_pdf_version(id) ON DELETE CASCADE,
    pagina INTEGER NOT NULL,
    texto_limpio TEXT NOT NULL,
    sha256_texto_original CHAR(64) NOT NULL,
    caracteres INTEGER NOT NULL,
    alertas JSONB NOT NULL DEFAULT '[]'::jsonb,
    PRIMARY KEY (version_id, pagina)
);
CREATE TABLE IF NOT EXISTS sea_fragmento (
    version_id BIGINT NOT NULL REFERENCES sea_pdf_version(id) ON DELETE CASCADE,
    orden INTEGER NOT NULL,
    pagina_inicio INTEGER NOT NULL,
    pagina_fin INTEGER NOT NULL,
    offset_inicio INTEGER NOT NULL,
    offset_fin INTEGER NOT NULL,
    texto TEXT NOT NULL,
    sha256_texto CHAR(64) NOT NULL,
    algoritmo VARCHAR(100) NOT NULL,
    creado_en TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (version_id, orden)
);
CREATE INDEX IF NOT EXISTS sea_fragmento_pagina_idx ON sea_fragmento(version_id, pagina_inicio);
CREATE INDEX IF NOT EXISTS sea_fragmento_texto_fts_idx
    ON sea_fragmento USING GIN (to_tsvector('spanish', texto));

CREATE TABLE IF NOT EXISTS sea_preparacion_lote (
    id BIGSERIAL PRIMARY KEY,
    estado VARCHAR(32) NOT NULL DEFAULT 'EN_PROCESO',
    iniciado_en TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    finalizado_en TIMESTAMPTZ,
    total INTEGER NOT NULL DEFAULT 0,
    procesados INTEGER NOT NULL DEFAULT 0,
    preparados INTEGER NOT NULL DEFAULT 0,
    omitidos INTEGER NOT NULL DEFAULT 0,
    errores INTEGER NOT NULL DEFAULT 0,
    mensaje TEXT
);

-- Preparación derivada: los originales del catálogo anterior nunca se reemplazan.
CREATE TABLE IF NOT EXISTS datos_preparacion (
    id BIGSERIAL PRIMARY KEY,
    origen_tipo VARCHAR(30) NOT NULL,
    origen_id TEXT NOT NULL,
    sha256_original CHAR(64) NOT NULL,
    algoritmo TEXT NOT NULL,
    parametros JSONB NOT NULL,
    parametros_sha256 CHAR(64) NOT NULL,
    resultado JSONB NOT NULL,
    estado VARCHAR(40) NOT NULL DEFAULT 'PENDIENTE_REVISION',
    creado_en TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE(origen_tipo,origen_id,sha256_original,algoritmo,parametros_sha256)
);
CREATE INDEX IF NOT EXISTS datos_preparacion_origen_idx ON datos_preparacion(origen_tipo,origen_id,id DESC);

CREATE TABLE IF NOT EXISTS datos_proyecto (
    expediente_id TEXT PRIMARY KEY,
    tipo VARCHAR(8) NOT NULL,
    nombre TEXT NOT NULL,
    atributos JSONB NOT NULL,
    geometria JSONB,
    fuente_url TEXT NOT NULL,
    consultado_en TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE TABLE IF NOT EXISTS datos_proyecto_version (
    id BIGSERIAL PRIMARY KEY,
    expediente_id TEXT NOT NULL REFERENCES datos_proyecto(expediente_id),
    sha256 CHAR(64) NOT NULL,
    datos JSONB NOT NULL,
    observado_en TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE(expediente_id,sha256)
);
CREATE TABLE IF NOT EXISTS datos_documento (
    id BIGSERIAL PRIMARY KEY,
    expediente_id TEXT NOT NULL REFERENCES datos_proyecto(expediente_id),
    url TEXT NOT NULL,
    titulo TEXT NOT NULL,
    tipo TEXT NOT NULL,
    metadatos JSONB NOT NULL DEFAULT '{}'::jsonb,
    prioridad INTEGER NOT NULL DEFAULT 10,
    estado VARCHAR(40) NOT NULL DEFAULT 'PENDIENTE',
    mensaje TEXT,
    consultado_en TIMESTAMPTZ,
    UNIQUE(expediente_id,url)
);
CREATE INDEX IF NOT EXISTS datos_documento_estado_idx ON datos_documento(expediente_id,estado,prioridad DESC);
CREATE TABLE IF NOT EXISTS datos_documento_version (
    id BIGSERIAL PRIMARY KEY,
    documento_id BIGINT NOT NULL REFERENCES datos_documento(id),
    sha256 CHAR(64) NOT NULL,
    contenido BYTEA NOT NULL,
    content_type TEXT NOT NULL,
    url_final TEXT NOT NULL,
    texto TEXT,
    estructura JSONB,
    descargado_en TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE(documento_id,sha256)
);
CREATE TABLE IF NOT EXISTS datos_permiso_evidencia (
    id BIGSERIAL PRIMARY KEY,
    version_id BIGINT NOT NULL REFERENCES datos_documento_version(id),
    pagina INTEGER NOT NULL DEFAULT 0,
    bloque_id TEXT NOT NULL DEFAULT '',
    articulo TEXT NOT NULL,
    reglamento TEXT NOT NULL DEFAULT 'NO_IDENTIFICADO',
    estado TEXT NOT NULL DEFAULT 'NO_DETERMINADO',
    tipo_evidencia TEXT NOT NULL DEFAULT 'MENCION',
    cita TEXT NOT NULL,
    offset_inicio INTEGER NOT NULL,
    offset_fin INTEGER NOT NULL,
    sha256_cita CHAR(64) NOT NULL,
    validado_humano BOOLEAN NOT NULL DEFAULT FALSE,
    creado_en TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE(version_id,pagina,bloque_id,articulo,offset_inicio)
);
CREATE TABLE IF NOT EXISTS datos_tarea (
    id BIGSERIAL PRIMARY KEY,
    tipo TEXT NOT NULL,
    estado VARCHAR(40) NOT NULL DEFAULT 'EN_COLA',
    parametros JSONB NOT NULL,
    resultado JSONB,
    mensaje TEXT,
    creada_en TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    finalizada_en TIMESTAMPTZ
);

-- Índice derivado de guías PAS y matrices documentales; nunca modifica las evidencias originales.
CREATE TABLE IF NOT EXISTS datos_guia_pas (
    id BIGSERIAL PRIMARY KEY,
    version_id BIGINT NOT NULL REFERENCES sea_pdf_version(id),
    algoritmo TEXT NOT NULL,
    sha256_resultado CHAR(64) NOT NULL,
    datos JSONB NOT NULL,
    creado_en TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE(version_id,algoritmo,sha256_resultado)
);
CREATE TABLE IF NOT EXISTS datos_matriz_proyecto (
    id BIGSERIAL PRIMARY KEY,
    expediente_id TEXT NOT NULL REFERENCES datos_proyecto(expediente_id),
    algoritmo TEXT NOT NULL,
    sha256_resultado CHAR(64) NOT NULL,
    datos JSONB NOT NULL,
    creado_en TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE(expediente_id,algoritmo,sha256_resultado)
);
CREATE TABLE IF NOT EXISTS datos_fuente_espera (
    host TEXT PRIMARY KEY,
    reintentar_desde TIMESTAMPTZ NOT NULL,
    motivo TEXT NOT NULL,
    actualizado_en TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- Extracciones RCA versionadas: campos literales y trazabilidad, sin inferencia de una LLM.
CREATE TABLE IF NOT EXISTS datos_rca_extraccion (
    id BIGSERIAL PRIMARY KEY,
    expediente_id TEXT NOT NULL REFERENCES datos_proyecto(expediente_id),
    version_id BIGINT NOT NULL REFERENCES datos_documento_version(id),
    algoritmo TEXT NOT NULL,
    sha256_resultado CHAR(64) NOT NULL,
    datos JSONB NOT NULL,
    creado_en TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE(version_id,algoritmo,sha256_resultado)
);

-- Proyecto Mundus (B03, contrato C2). La cabecera guarda los datos de búsqueda y la versión vigente.
CREATE TABLE IF NOT EXISTS mundus_proyecto (
    id BIGSERIAL PRIMARY KEY,
    nombre TEXT NOT NULL,
    tipo_ingreso TEXT NOT NULL CHECK (tipo_ingreso IN ('DIA','EIA')),
    tipologia_literal TEXT NOT NULL,
    regiones TEXT[] NOT NULL CHECK (cardinality(regiones) > 0),
    version_actual INT NOT NULL DEFAULT 1 CHECK (version_actual > 0),
    creado_en TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    actualizado_en TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
-- Cada versión guarda el C2 completo en datos. La v1 es siempre CREACION y desde la v2 se exige
-- uno de los 4 motivos de Mundus (D5, D20).
CREATE TABLE IF NOT EXISTS mundus_proyecto_version (
    id BIGSERIAL PRIMARY KEY,
    proyecto_id BIGINT NOT NULL REFERENCES mundus_proyecto(id),
    version INT NOT NULL CHECK (version > 0),
    datos JSONB NOT NULL,
    motivo_cambio TEXT NOT NULL CHECK (motivo_cambio IN
        ('CREACION','CAMBIO_PROYECTO','ANTECEDENTES_FALTANTES','REVISION_CLIENTE','LEVANTAMIENTO_COMENTARIOS')),
    creado_por TEXT NOT NULL DEFAULT 'sin_usuario',
    creado_en TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (proyecto_id, version),
    CHECK ((version = 1) = (motivo_cambio = 'CREACION'))
);
-- Mundus exige que todas las modificaciones sean trazables (D5): las versiones son de solo inserción.
-- Las reglas convierten cualquier modificación o borrado de una versión en una operación sin efecto,
-- incluso si se ejecuta SQL a mano. Se usan RULE y no un trigger porque spring.sql.init divide este
-- archivo en cada punto y coma y cortaría el cuerpo de una función plpgsql.
CREATE OR REPLACE RULE mundus_proyecto_version_sin_update AS
    ON UPDATE TO mundus_proyecto_version DO INSTEAD NOTHING;
CREATE OR REPLACE RULE mundus_proyecto_version_sin_delete AS
    ON DELETE TO mundus_proyecto_version DO INSTEAD NOTHING;

-- Textos rechazados por SanitizadorEntrada (B04). Solo se guarda el hash del texto, no su contenido.
-- El conteo por patrón es la métrica de intentos de inyección bloqueados para el informe.
CREATE TABLE IF NOT EXISTS mundus_rechazo_entrada (
    id BIGSERIAL PRIMARY KEY,
    campo TEXT NOT NULL,
    patron TEXT NOT NULL,
    sha256_texto CHAR(64) NOT NULL,
    creado_en TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS mundus_rechazo_entrada_patron_idx ON mundus_rechazo_entrada(patron, creado_en DESC);

CREATE EXTENSION IF NOT EXISTS vector;

CREATE TABLE IF NOT EXISTS fragmento_embedding (
    sea_fragmento_version_id BIGINT NOT NULL,
    sea_fragmento_orden INTEGER NOT NULL,
    embedding vector(768),
    FOREIGN KEY (sea_fragmento_version_id, sea_fragmento_orden) 
        REFERENCES sea_fragmento(version_id, orden) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS consulta_registro (
    id BIGSERIAL PRIMARY KEY,
    creado_en TIMESTAMPTZ DEFAULT now(),
    tipo_proyecto TEXT, 
    region TEXT,
    modelo TEXT, 
    uso_respaldo BOOLEAN,
    tokens_entrada INT, 
    tokens_salida INT,
    latencia_ms INT, 
    costo_estimado_usd NUMERIC(10,6),
    fragmentos_recuperados INT, 
    citas_descartadas INT
);

-- Base vectorial para RAG (E2): guías del SEA y DdP de proyectos
CREATE TABLE IF NOT EXISTS rag_fragmento (
    id TEXT PRIMARY KEY,
    fuente_tipo TEXT NOT NULL,
    documento_id BIGINT,
    expediente_id TEXT,
    titulo TEXT,
    tipologia TEXT,
    seccion_ddp TEXT,
    pagina INT,
    texto TEXT NOT NULL,
    sha256_texto TEXT NOT NULL,
    modelo_embedding TEXT NOT NULL,
    embedding vector(768) NOT NULL,
    tsv tsvector GENERATED ALWAYS AS (to_tsvector('spanish', texto)) STORED,
    indexado_en TIMESTAMPTZ DEFAULT now()
);

ALTER TABLE rag_fragmento ADD COLUMN IF NOT EXISTS secciones_ddp TEXT[] NOT NULL DEFAULT '{}';
ALTER TABLE rag_fragmento ADD COLUMN IF NOT EXISTS seccion_ddp_origen TEXT;
ALTER TABLE rag_fragmento ADD COLUMN IF NOT EXISTS fuente_url TEXT;

CREATE TABLE IF NOT EXISTS mundus_preinforme (
    id BIGSERIAL PRIMARY KEY,
    proyecto_id BIGINT NOT NULL REFERENCES mundus_proyecto(id),
    proyecto_version INT NOT NULL,
    version_agente TEXT,
    version INT NOT NULL,
    estado TEXT NOT NULL,
    secciones_total INT NOT NULL DEFAULT 0,
    secciones_listas INT NOT NULL DEFAULT 0,
    creado_en TIMESTAMPTZ DEFAULT now(),
    UNIQUE (proyecto_id, version)
);
ALTER TABLE mundus_preinforme
    ADD COLUMN IF NOT EXISTS version_agente TEXT;
CREATE TABLE IF NOT EXISTS mundus_preinforme_seccion (
    id BIGSERIAL PRIMARY KEY,
    preinforme_id BIGINT NOT NULL REFERENCES mundus_preinforme(id),
    orden INT NOT NULL,
    codigo TEXT NOT NULL,
    estado TEXT,
    contenido JSONB NOT NULL,
    modelo TEXT,
    uso_respaldo BOOLEAN,
    tokens_entrada INT,
    tokens_salida INT,
    latencia_ms INT,
    costo_usd NUMERIC(10,6),
    evidencias_descartadas INT,
    UNIQUE (preinforme_id, codigo)
);

CREATE INDEX IF NOT EXISTS rag_emb_hnsw ON rag_fragmento USING hnsw (embedding vector_cosine_ops);
CREATE INDEX IF NOT EXISTS rag_tsv ON rag_fragmento USING gin (tsv);
CREATE INDEX IF NOT EXISTS rag_filtros ON rag_fragmento (fuente_tipo, tipologia, seccion_ddp);

CREATE TABLE IF NOT EXISTS ddp_documento (
    id BIGSERIAL PRIMARY KEY,
    expediente TEXT NOT NULL,
    nombre TEXT NOT NULL,
    tipologia TEXT NOT NULL,
    forma_presentacion TEXT NOT NULL CHECK (forma_presentacion IN ('DIA', 'EIA')),
    fecha_ingreso DATE NOT NULL,
    estado TEXT NOT NULL,
    url TEXT NOT NULL,
    sha256 TEXT NOT NULL,
    pdf BYTEA NOT NULL,
    secciones_indice INTEGER NOT NULL,
    secciones_detectadas INTEGER NOT NULL,
    fuente JSONB NOT NULL,
    UNIQUE (expediente, sha256)
);
CREATE INDEX IF NOT EXISTS ddp_documento_tipologia ON ddp_documento (tipologia);

CREATE TABLE IF NOT EXISTS ddp_fragmento (
    id TEXT PRIMARY KEY,
    documento_id BIGINT NOT NULL REFERENCES ddp_documento(id) ON DELETE CASCADE,
    seccion_ddp TEXT,
    pagina INTEGER NOT NULL CHECK (pagina > 0),
    texto TEXT NOT NULL,
    fragmento JSONB NOT NULL,
    excluido BOOLEAN NOT NULL
);
CREATE INDEX IF NOT EXISTS ddp_fragmento_documento ON ddp_fragmento (documento_id);

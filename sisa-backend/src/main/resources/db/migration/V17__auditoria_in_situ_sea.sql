-- Flyway V17: Auditorías In Situ sobre grupos SEA reales (filtradas por sede, campus, horario actual y escalamientos)
CREATE TABLE IF NOT EXISTS auditorias_in_situ_sea (
    id BIGSERIAL PRIMARY KEY,
    sede_id BIGINT,
    sede_codigo VARCHAR(20),
    campus VARCHAR(100) NOT NULL,
    aula VARCHAR(80),
    sea_grupo_id VARCHAR(64),
    codigo_grupo VARCHAR(30),
    tipo_clase VARCHAR(30),
    carrera_codigo VARCHAR(30),
    materia_codigo VARCHAR(40),
    materia_nombre VARCHAR(200) NOT NULL,
    docente_ci VARCHAR(30),
    docente_nombre VARCHAR(200) NOT NULL,
    horario_clase VARCHAR(80),
    accion_carrera_id BIGINT,
    auditor_id BIGINT,
    auditor_username VARCHAR(80),
    auditor_nombre VARCHAR(150),
    fecha_hora_auditoria TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    docente_presente BOOLEAN NOT NULL DEFAULT TRUE,
    puntualidad VARCHAR(30) NOT NULL DEFAULT 'PUNTUAL',
    cumple_saberes BOOLEAN NOT NULL DEFAULT TRUE,
    cumple_secuencia BOOLEAN NOT NULL DEFAULT TRUE,
    cumple_instrumentos BOOLEAN NOT NULL DEFAULT TRUE,
    concordancia_tema VARCHAR(40) NOT NULL DEFAULT 'CONFORME',
    momento_observado VARCHAR(40) NOT NULL DEFAULT 'DESARROLLO',
    recursos_verificados JSONB NOT NULL DEFAULT '[]'::jsonb,
    estudiantes_presentes INT NOT NULL DEFAULT 0,
    estudiantes_inscritos INT NOT NULL DEFAULT 0,
    resultado VARCHAR(30) NOT NULL DEFAULT 'CONFORME',
    hallazgos TEXT,
    hash_firma_digital VARCHAR(64) NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_aud_sea_sede_campus
    ON auditorias_in_situ_sea(sede_id, campus, fecha_hora_auditoria DESC);

CREATE INDEX IF NOT EXISTS idx_aud_sea_materia
    ON auditorias_in_situ_sea(materia_codigo, docente_ci);

CREATE INDEX IF NOT EXISTS idx_aud_sea_accion
    ON auditorias_in_situ_sea(accion_carrera_id);

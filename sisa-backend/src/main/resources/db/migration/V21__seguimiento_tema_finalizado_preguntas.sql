-- ============================================================================
-- Flyway Migration: V21__seguimiento_tema_finalizado_preguntas.sql
-- Module: Control de Cierre de Tema / Unidad y Banco de Preguntas en Aula
-- ============================================================================

ALTER TABLE seguimientos_clases
    ADD COLUMN IF NOT EXISTS tema_finalizado BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS unidad_finalizada VARCHAR(300),
    ADD COLUMN IF NOT EXISTS preguntas_texto TEXT,
    ADD COLUMN IF NOT EXISTS preguntas_archivo_nombre VARCHAR(255),
    ADD COLUMN IF NOT EXISTS preguntas_archivo_tipo VARCHAR(150),
    ADD COLUMN IF NOT EXISTS preguntas_archivo_tamano BIGINT,
    ADD COLUMN IF NOT EXISTS preguntas_subidas_en TIMESTAMP WITH TIME ZONE;

CREATE TABLE IF NOT EXISTS seguimientos_preguntas_archivos (
    id BIGSERIAL PRIMARY KEY,
    seguimiento_id BIGINT NOT NULL REFERENCES seguimientos_clases(id) ON DELETE CASCADE,
    archivo_nombre VARCHAR(255) NOT NULL,
    archivo_tipo VARCHAR(150) NOT NULL,
    archivo_tamano BIGINT NOT NULL,
    archivo_datos BYTEA NOT NULL,
    creado_en TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    actualizado_en TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_seg_preg_archivo_seguimiento UNIQUE (seguimiento_id)
);

CREATE INDEX IF NOT EXISTS idx_seguimientos_tema_finalizado
    ON seguimientos_clases(materia_codigo, tema_finalizado);

-- Add item-level checklist JSONB columns and class reposicion (make-up session) tracking to seguimientos_clases
ALTER TABLE IF EXISTS seguimientos_clases
    ADD COLUMN IF NOT EXISTS saberes_planificados JSONB NOT NULL DEFAULT '[]'::jsonb,
    ADD COLUMN IF NOT EXISTS saberes_cumplidos_detalle JSONB NOT NULL DEFAULT '[]'::jsonb,
    ADD COLUMN IF NOT EXISTS instrumentos_planificados JSONB NOT NULL DEFAULT '[]'::jsonb,
    ADD COLUMN IF NOT EXISTS instrumentos_cumplidos_detalle JSONB NOT NULL DEFAULT '[]'::jsonb,
    ADD COLUMN IF NOT EXISTS es_reposicion BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS seguimiento_origen_id BIGINT REFERENCES seguimientos_clases(id) ON DELETE SET NULL,
    ADD COLUMN IF NOT EXISTS sesion_origen_numero INTEGER,
    ADD COLUMN IF NOT EXISTS estado_reposicion VARCHAR(25) NOT NULL DEFAULT 'NO_APLICA',
    ADD COLUMN IF NOT EXISTS aula_reposicion VARCHAR(120),
    ADD COLUMN IF NOT EXISTS horario_reposicion VARCHAR(60);

CREATE INDEX IF NOT EXISTS idx_seguimiento_origen_id
    ON seguimientos_clases(seguimiento_origen_id);

CREATE INDEX IF NOT EXISTS idx_seguimiento_materia_reposicion
    ON seguimientos_clases(materia_codigo, es_reposicion);

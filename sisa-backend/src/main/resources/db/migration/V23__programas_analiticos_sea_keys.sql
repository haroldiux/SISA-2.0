ALTER TABLE programas_analiticos ALTER COLUMN asignacion_id DROP NOT NULL;
ALTER TABLE programas_analiticos ADD COLUMN IF NOT EXISTS materia_codigo VARCHAR(60);
ALTER TABLE programas_analiticos ADD COLUMN IF NOT EXISTS materia_nombre VARCHAR(255);
ALTER TABLE programas_analiticos ADD COLUMN IF NOT EXISTS docente_ci VARCHAR(60);
ALTER TABLE programas_analiticos ADD COLUMN IF NOT EXISTS carrera_codigo VARCHAR(60);
CREATE INDEX IF NOT EXISTS idx_programas_analiticos_materia_codigo ON programas_analiticos (materia_codigo);

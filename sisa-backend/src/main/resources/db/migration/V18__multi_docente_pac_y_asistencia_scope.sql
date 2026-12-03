-- ============================================================================
-- Flyway Migration: V18__multi_docente_pac_y_asistencia_scope.sql
-- Purpose: Support multi-teacher (theory/practice/group) accountability in
--          attendance & tracking, direct student/teacher transverse queries,
--          and dual TEORICO/PRACTICO PAC storage per course/teacher.
-- ============================================================================

-- 1. Enrich asistencias_sesiones with teacher CI, name, career, and Matriz 7 link
ALTER TABLE IF EXISTS asistencias_sesiones
    ADD COLUMN IF NOT EXISTS docente_ci VARCHAR(30),
    ADD COLUMN IF NOT EXISTS docente_nombre VARCHAR(150),
    ADD COLUMN IF NOT EXISTS carrera_codigo VARCHAR(30),
    ADD COLUMN IF NOT EXISTS sesion_matriz7_id BIGINT;

CREATE INDEX IF NOT EXISTS idx_asistencias_sesiones_docente ON asistencias_sesiones(docente_ci);
CREATE INDEX IF NOT EXISTS idx_asistencias_sesiones_carrera ON asistencias_sesiones(carrera_codigo);
CREATE INDEX IF NOT EXISTS idx_asistencias_estudiantes_codigo ON asistencias_estudiantes(estudiante_codigo);

-- 2. Allow dual TEORICO + PRACTICO PACs per assignment or SEA subject/teacher
ALTER TABLE IF EXISTS pacs DROP CONSTRAINT IF EXISTS pacs_asignacion_id_key;
ALTER TABLE IF EXISTS pacs ALTER COLUMN asignacion_id DROP NOT NULL;

ALTER TABLE IF EXISTS pacs
    ADD COLUMN IF NOT EXISTS materia_codigo VARCHAR(30),
    ADD COLUMN IF NOT EXISTS docente_ci VARCHAR(30),
    ADD COLUMN IF NOT EXISTS carrera_codigo VARCHAR(30);

UPDATE pacs SET pac_type = 'TEORICO' WHERE pac_type IS NULL;

-- Backfill metadata from linked assignments where available
UPDATE pacs p
SET
    materia_codigo = COALESCE(p.materia_codigo, UPPER(asig.codigo)),
    docente_ci = COALESCE(p.docente_ci, u.ci),
    carrera_codigo = COALESCE(p.carrera_codigo, UPPER(car.codigo))
FROM asignaciones_docentes ad
JOIN asignaturas asig ON ad.asignatura_id = asig.id
JOIN usuarios u ON ad.docente_id = u.id
JOIN carreras car ON ad.carrera_id = car.id
WHERE p.asignacion_id = ad.id;

CREATE UNIQUE INDEX IF NOT EXISTS uq_pacs_asignacion_pactype
    ON pacs (asignacion_id, pac_type)
    WHERE asignacion_id IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_pacs_materia_docente_type
    ON pacs(materia_codigo, docente_ci, pac_type);

-- 3. Index seguimientos_clases by docente_ci for transverse teacher report
CREATE INDEX IF NOT EXISTS idx_seguimientos_docente_ci ON seguimientos_clases(docente_ci);

-- ============================================================================
-- Flyway Migration: V19__purge_legacy_demo_data.sql
-- Purpose:
--   1. Register all 9 official UNITEPC branch offices in sedes and clean
--      campus-named pseudo-sedes created by prior auto-provisioning bug.
--   2. Purge hardcoded/synthetic demo records inherited from V2/V3/V4/V8/V9
--      without touching real SEA gateway catalog or real user data.
--   3. Align active term 2-2026 in gestiones.
--   4. Add nullable seed_tag column to track isolated on-demand DB test seeds.
-- ============================================================================

-- 1. Ensure all 9 official UNITEPC branch offices exist in sedes
INSERT INTO sedes (codigo, nombre, departamento, activo) VALUES
    ('CBB', 'Sede Central Cochabamba', 'Cochabamba', TRUE),
    ('LPZ', 'Sede Regional La Paz', 'La Paz', TRUE),
    ('EAL', 'Sede Regional El Alto', 'La Paz', TRUE),
    ('CBJ', 'Sede Regional Cobija', 'Pando', TRUE),
    ('STC', 'Sede Regional Santa Cruz', 'Santa Cruz', TRUE),
    ('IVI', 'Sub Sede Ivirgarzama', 'Cochabamba', TRUE),
    ('CVI', 'Sub Sede Caranavi', 'La Paz', TRUE),
    ('GUA', 'Sub Sede Guayaramerín', 'Beni', TRUE),
    ('PTO', 'Sub Sede Puerto Quijarro', 'Santa Cruz', TRUE)
ON CONFLICT (codigo) DO NOTHING;

-- 2. Remap campus-named pseudo-sedes created by old SeaDocenteAutoProvisionService
DO $$
DECLARE
    rec RECORD;
    v_target_sede_id BIGINT;
BEGIN
    FOR rec IN
        SELECT id, UPPER(codigo) AS cod, UPPER(nombre) AS nom
        FROM sedes
        WHERE UPPER(codigo) NOT IN ('CBB', 'CBA', 'LPZ', 'EAL', 'CBJ', 'STC', 'IVI', 'CVI', 'GUA', 'PTO')
    LOOP
        v_target_sede_id := NULL;
        IF rec.cod IN ('JUAN PABLO', 'CAMPUS JUA', 'FLORIDA', 'ARTS', 'FELIX ZAMB', 'COLONIAL')
           OR rec.nom LIKE '%JUAN PABLO%' OR rec.nom LIKE '%FLORIDA%' OR rec.nom LIKE '%ARTS%' OR rec.nom LIKE '%ZAMBRANA%' OR rec.nom LIKE '%COLONIAL%' THEN
            SELECT id INTO v_target_sede_id FROM sedes WHERE codigo IN ('CBB', 'CBA') ORDER BY id LIMIT 1;
        ELSIF rec.cod IN ('MIRAFLORES') OR rec.nom LIKE '%MIRAFLORES%' THEN
            SELECT id INTO v_target_sede_id FROM sedes WHERE codigo = 'LPZ' LIMIT 1;
        ELSIF rec.cod IN ('CANDELARIA', 'CLINICA OD', 'PARAÍSO', 'PARAISO', 'VILLA ADEL')
              OR rec.nom LIKE '%CANDELARIA%' OR rec.nom LIKE '%CLINICA%' OR rec.nom LIKE '%PARA%' OR rec.nom LIKE '%VILLA ADELA%' THEN
            SELECT id INTO v_target_sede_id FROM sedes WHERE codigo = 'EAL' LIMIT 1;
        ELSIF rec.cod IN ('LA AMISTAD') OR rec.nom LIKE '%AMISTAD%' THEN
            SELECT id INTO v_target_sede_id FROM sedes WHERE codigo = 'CBJ' LIMIT 1;
        ELSIF rec.cod IN ('CACHUELA E', 'MAMORE') OR rec.nom LIKE '%CACHUELA%' OR rec.nom LIKE '%MAMORE%' THEN
            SELECT id INTO v_target_sede_id FROM sedes WHERE codigo = 'GUA' LIMIT 1;
        ELSIF rec.cod IN ('SEÑOR DE M', 'SENOR DE M') OR rec.nom LIKE '%MAYO%' THEN
            SELECT id INTO v_target_sede_id FROM sedes WHERE codigo = 'IVI' LIMIT 1;
        ELSIF rec.cod IN ('CAMPUS PAN', 'CAMPUS TUY') OR rec.nom LIKE '%PANTANAL%' OR rec.nom LIKE '%TUYUYU%' THEN
            SELECT id INTO v_target_sede_id FROM sedes WHERE codigo = 'PTO' LIMIT 1;
        ELSIF rec.cod IN ('PROGRESO') OR rec.nom LIKE '%PROGRESO%' THEN
            SELECT id INTO v_target_sede_id FROM sedes WHERE codigo = 'STC' LIMIT 1;
        END IF;

        IF v_target_sede_id IS NOT NULL AND v_target_sede_id <> rec.id THEN
            BEGIN
                UPDATE usuarios SET sede_id = v_target_sede_id WHERE sede_id = rec.id;
                UPDATE usuario_asignaciones_academicas SET sede_id = v_target_sede_id WHERE sede_id = rec.id;
                UPDATE campus SET sede_id = v_target_sede_id WHERE sede_id = rec.id;
                UPDATE auditorias_in_situ_sea SET sede_id = v_target_sede_id WHERE sede_id = rec.id;
                UPDATE seguimiento_acciones_carrera SET sede_id = v_target_sede_id WHERE sede_id = rec.id;

                DELETE FROM sedes s
                WHERE s.id = rec.id
                  AND NOT EXISTS (SELECT 1 FROM usuarios u WHERE u.sede_id = s.id)
                  AND NOT EXISTS (SELECT 1 FROM campus c WHERE c.sede_id = s.id);
            EXCEPTION WHEN OTHERS THEN
                NULL;
            END;
        END IF;
    END LOOP;
END $$;

-- 3. Purge legacy synthetic demo data from V2 / V3 / V4 / V8 / V9
DELETE FROM reincidencias_docentes
WHERE motivo LIKE 'Notificación formal preventiva de registro de puntualidad docente%';

DELETE FROM auditorias_in_situ
WHERE hash_firma_digital = 'e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855';

DELETE FROM seguimientos_clases
WHERE docente_ci IN ('4892104', '3719024', '5291038')
   OR (
       materia_codigo IN ('SIS-213', 'SIS-311', 'MAT-101')
       AND carrera_codigo = 'CARSIS'
       AND (
           tema_oficial LIKE 'Tema %:%'
           OR tema_ejecutado LIKE 'Tema % dictado con pizarra acrílica'
           OR tema_ejecutado LIKE 'Tema % desarrollado en aula de laboratorio'
           OR tema_ejecutado LIKE 'Tema % ejecutado conforme a la planificación didáctica'
       )
   );

DELETE FROM seguimiento_acciones_carrera
WHERE materia_codigo = 'MAT-101'
  AND docente_nombre = 'Ing. Jaime Villarroel Soliz';

-- Delete synthetic provisional PACs and V2/V9 demo PACs (cascades to sesiones_matriz7 -> planes_clase -> momentos_pedagogicos)
DELETE FROM pacs
WHERE id IN (
    SELECT DISTINCT sm.pac_id
    FROM sesiones_matriz7 sm
    WHERE sm.contenido_especifico LIKE 'Desarrollo temático de la sesión semanal número %'
       OR sm.unidad_tematica LIKE 'Unidad %: Estructuras de Datos y Algoritmos Avanzados'
       OR (sm.unidad_tematica = 'Unidad III: Mapeo Objeto-Relacional y Persistencia JPA'
           AND sm.contenido_especifico = 'Configuración de Entidades, Relaciones y Ciclo de Vida en Spring Data JPA')
);

-- Delete offline static SEA mock fixtures from V3/V4/V9 (real SEA rows use UUID IDs)
DELETE FROM sea_grupos
WHERE id IN (
    'grp-sis213-g1', 'grp-sis213-g2', 'grp-sis311-g1', 'grp-mat101-g1', 'grp-sis412-g1',
    'grp-ind211-g1', 'grp-idi101-g1', 'grp-sis101-g1', 'grp-sis101-g2', 'grp-med101-g1'
);

DELETE FROM sea_materias
WHERE id IN (
    'mat-sis213', 'mat-ind211', 'mat-idi101', 'mat-sis101',
    'mat-med101', 'mat-sis311', 'mat-mat101', 'mat-sis412'
)
  AND NOT EXISTS (SELECT 1 FROM sea_grupos g WHERE g.materia_id = sea_materias.id);

DELETE FROM sea_carreras
WHERE id IN (
    'car-sistemas-cbba', 'car-industrial-cbba', 'car-medicina-cbba', 'car-facefa-cbba', 'car-derecho-cbba'
)
  AND NOT EXISTS (SELECT 1 FROM sea_materias m WHERE m.carrera_id = sea_carreras.id);

DELETE FROM sea_sedes
WHERE id IN ('sede-cbba', 'sede-lpz', 'sede-scz', 'sede-cbb-tun', 'sede-oru')
  AND NOT EXISTS (SELECT 1 FROM sea_carreras sc WHERE sc.sede_codigo = sea_sedes.codigo);

-- Remove unreferenced default synthetic assignments from _createDefaultAssignment / V2 offline teachers
DELETE FROM asignaciones_docentes ad
WHERE (
    ad.docente_id IN (SELECT id FROM usuarios WHERE username IN ('docente.cbb', 'docente.lpz', 'docente.eal', 'docente.cbj'))
    OR (ad.aula = 'Aula-301' AND ad.dias_semana = 'LUNES,MIERCOLES' AND ad.horario_inicio = '07:30:00')
)
  AND NOT EXISTS (SELECT 1 FROM pacs p WHERE p.asignacion_id = ad.id)
  AND NOT EXISTS (SELECT 1 FROM programas_analiticos pa WHERE pa.asignacion_id = ad.id)
  AND NOT EXISTS (SELECT 1 FROM auditorias_in_situ au WHERE au.asignacion_id = ad.id);

-- 4. Align active management term with SEA active term (2-2026)
UPDATE gestiones SET estado = 'CERRADA' WHERE codigo = '1-2026' AND estado = 'EN_CURSO';
UPDATE gestiones SET estado = 'EN_CURSO' WHERE codigo = '2-2026';

-- 5. Add explicit isolation column for on-demand DB test seeding
ALTER TABLE IF EXISTS asignaciones_docentes ADD COLUMN IF NOT EXISTS seed_tag VARCHAR(40);
ALTER TABLE IF EXISTS programas_analiticos ADD COLUMN IF NOT EXISTS seed_tag VARCHAR(40);
ALTER TABLE IF EXISTS pacs ADD COLUMN IF NOT EXISTS seed_tag VARCHAR(40);
ALTER TABLE IF EXISTS planes_clase ADD COLUMN IF NOT EXISTS seed_tag VARCHAR(40);
ALTER TABLE IF EXISTS seguimientos_clases ADD COLUMN IF NOT EXISTS seed_tag VARCHAR(40);
ALTER TABLE IF EXISTS asistencias_sesiones ADD COLUMN IF NOT EXISTS seed_tag VARCHAR(40);
ALTER TABLE IF EXISTS seguimiento_acciones_carrera ADD COLUMN IF NOT EXISTS seed_tag VARCHAR(40);
ALTER TABLE IF EXISTS seguimiento_acciones_estudiantiles ADD COLUMN IF NOT EXISTS seed_tag VARCHAR(40);
ALTER TABLE IF EXISTS auditorias_in_situ_sea ADD COLUMN IF NOT EXISTS seed_tag VARCHAR(40);

CREATE INDEX IF NOT EXISTS idx_asig_doc_seed_tag ON asignaciones_docentes(seed_tag);
CREATE INDEX IF NOT EXISTS idx_pacs_seed_tag ON pacs(seed_tag);
CREATE INDEX IF NOT EXISTS idx_seg_clases_seed_tag ON seguimientos_clases(seed_tag);
CREATE INDEX IF NOT EXISTS idx_asist_ses_seed_tag ON asistencias_sesiones(seed_tag);
CREATE INDEX IF NOT EXISTS idx_aud_sea_seed_tag ON auditorias_in_situ_sea(seed_tag);

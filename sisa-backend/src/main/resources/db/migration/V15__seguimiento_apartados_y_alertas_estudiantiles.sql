-- Flyway V15: Apartados de cumplimiento en seguimiento docente + acciones tempranas de apoyo estudiantil
ALTER TABLE seguimientos_clases
    ADD COLUMN IF NOT EXISTS saberes_cumplidos BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN IF NOT EXISTS instrumentos_cumplidos BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN IF NOT EXISTS motivo_dificultad VARCHAR(255);

CREATE TABLE IF NOT EXISTS seguimiento_acciones_estudiantiles (
    id BIGSERIAL PRIMARY KEY,
    materia_codigo VARCHAR(30) NOT NULL,
    materia_nombre VARCHAR(200),
    carrera_codigo VARCHAR(30) NOT NULL DEFAULT 'CARSIS',
    gestion_codigo VARCHAR(20) NOT NULL DEFAULT '2-2026',
    estudiante_codigo VARCHAR(60) NOT NULL,
    estudiante_nombre VARCHAR(200) NOT NULL,
    tipo_alerta VARCHAR(40) NOT NULL DEFAULT 'PREVENTIVO',
    tipo_accion VARCHAR(60) NOT NULL DEFAULT 'ENTREVISTA_APOYO',
    detalle TEXT NOT NULL,
    estado VARCHAR(25) NOT NULL DEFAULT 'ABIERTO',
    registrado_por_username VARCHAR(80),
    registrado_por_nombre VARCHAR(150),
    registrado_por_rol VARCHAR(40),
    creado_en TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    actualizado_en TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_seg_acc_est_materia_gestion
    ON seguimiento_acciones_estudiantiles(materia_codigo, gestion_codigo);

CREATE INDEX IF NOT EXISTS idx_seg_acc_est_carrera_gestion
    ON seguimiento_acciones_estudiantiles(carrera_codigo, gestion_codigo);

CREATE INDEX IF NOT EXISTS idx_seg_acc_est_codigo
    ON seguimiento_acciones_estudiantiles(estudiante_codigo, materia_codigo);

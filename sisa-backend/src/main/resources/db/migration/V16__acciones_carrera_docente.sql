-- Flyway V16: Acciones de seguimiento de Dirección de Carrera hacia docentes y escalamientos a Dirección Académica
CREATE TABLE IF NOT EXISTS seguimiento_acciones_carrera (
    id BIGSERIAL PRIMARY KEY,
    carrera_codigo VARCHAR(30) NOT NULL,
    materia_codigo VARCHAR(30) NOT NULL,
    materia_nombre VARCHAR(200),
    docente_ci VARCHAR(30),
    docente_nombre VARCHAR(200),
    sede_id BIGINT,
    gestion_codigo VARCHAR(20) NOT NULL DEFAULT '2-2026',
    tipo_accion VARCHAR(60) NOT NULL,
    severidad VARCHAR(30) NOT NULL DEFAULT 'PREVENTIVA',
    motivo_resumen VARCHAR(255) NOT NULL,
    detalle TEXT NOT NULL,
    estado VARCHAR(30) NOT NULL DEFAULT 'PENDIENTE',
    escalado_dir_academica BOOLEAN NOT NULL DEFAULT FALSE,
    fecha_compromiso DATE,
    respuesta_seguimiento TEXT,
    registrado_por_username VARCHAR(80),
    registrado_por_nombre VARCHAR(150),
    registrado_por_rol VARCHAR(40),
    creado_en TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    actualizado_en TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_seg_acc_car_carrera_gestion
    ON seguimiento_acciones_carrera(carrera_codigo, gestion_codigo);

CREATE INDEX IF NOT EXISTS idx_seg_acc_car_materia_gestion
    ON seguimiento_acciones_carrera(materia_codigo, gestion_codigo);

CREATE INDEX IF NOT EXISTS idx_seg_acc_car_escalado
    ON seguimiento_acciones_carrera(escalado_dir_academica, estado);

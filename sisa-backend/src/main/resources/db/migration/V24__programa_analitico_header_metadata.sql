-- V24: Persist Programa Analitico official header metadata (semestre, creditos, horas, hojas)
ALTER TABLE IF EXISTS programas_analiticos ADD COLUMN IF NOT EXISTS semestre VARCHAR(30);
ALTER TABLE IF EXISTS programas_analiticos ADD COLUMN IF NOT EXISTS creditos INTEGER;
ALTER TABLE IF EXISTS programas_analiticos ADD COLUMN IF NOT EXISTS horas_teoricas INTEGER;
ALTER TABLE IF EXISTS programas_analiticos ADD COLUMN IF NOT EXISTS horas_practicas INTEGER;
ALTER TABLE IF EXISTS programas_analiticos ADD COLUMN IF NOT EXISTS horas_semestre INTEGER;
ALTER TABLE IF EXISTS programas_analiticos ADD COLUMN IF NOT EXISTS numero_hojas INTEGER;

-- Flyway Migration: V20__seguimiento_ejes_transversales.sql
-- Agrega los tres ejes transversales opcionales en el seguimiento de clase:
-- Interacción Social, Internacionalización e Investigación.

ALTER TABLE seguimientos_clases
    ADD COLUMN IF NOT EXISTS interaccion_social BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS internacionalizacion BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS investigacion BOOLEAN NOT NULL DEFAULT FALSE;

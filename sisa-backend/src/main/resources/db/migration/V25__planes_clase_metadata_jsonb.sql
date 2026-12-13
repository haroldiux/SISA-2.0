-- Add JSONB metadata column on planes_clase to persist full didactic plan attributes
ALTER TABLE IF EXISTS planes_clase
    ADD COLUMN IF NOT EXISTS metadata JSONB NOT NULL DEFAULT '{}'::jsonb;

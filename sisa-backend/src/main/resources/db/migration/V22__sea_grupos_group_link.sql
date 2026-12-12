-- Store SEA group_link_id and is_lead on local sea_grupos mirror so common courses remain grouped across gateway fallback
ALTER TABLE sea_grupos ADD COLUMN IF NOT EXISTS group_link_id VARCHAR(120);
ALTER TABLE sea_grupos ADD COLUMN IF NOT EXISTS is_lead BOOLEAN;

DROP INDEX IF EXISTS idx_findings_ai_verdict;

ALTER TABLE findings
    DROP COLUMN IF EXISTS ai_verdict,
    DROP COLUMN IF EXISTS ai_confidence,
    DROP COLUMN IF EXISTS ai_explanation,
    DROP COLUMN IF EXISTS ai_suggested_fix,
    DROP COLUMN IF EXISTS ai_reviewed_at,
    DROP COLUMN IF EXISTS ai_reviewed;

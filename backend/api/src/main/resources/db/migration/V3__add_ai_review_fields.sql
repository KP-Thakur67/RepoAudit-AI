ALTER TABLE findings
    ADD COLUMN IF NOT EXISTS ai_verdict VARCHAR(30),
    ADD COLUMN IF NOT EXISTS ai_confidence DOUBLE PRECISION,
    ADD COLUMN IF NOT EXISTS ai_explanation TEXT,
    ADD COLUMN IF NOT EXISTS ai_suggested_fix TEXT,
    ADD COLUMN IF NOT EXISTS ai_reviewed_at TIMESTAMP;

CREATE INDEX IF NOT EXISTS idx_findings_ai_verdict
    ON findings(ai_verdict);

CREATE TABLE scanner_executions (
    id UUID PRIMARY KEY,
    scan_id UUID NOT NULL,
    scanner_name VARCHAR(100) NOT NULL,
    category VARCHAR(50) NOT NULL,
    execution_status VARCHAR(30) NOT NULL,
    finding_count INTEGER NOT NULL DEFAULT 0 CHECK (finding_count >= 0),
    error_message VARCHAR(500),
    started_at TIMESTAMP WITH TIME ZONE,
    finished_at TIMESTAMP WITH TIME ZONE,
    duration_ms BIGINT NOT NULL DEFAULT 0 CHECK (duration_ms >= 0),
    CONSTRAINT uq_scanner_executions_scan_scanner UNIQUE (scan_id, scanner_name),
    CONSTRAINT fk_scanner_executions_scan FOREIGN KEY (scan_id)
        REFERENCES scans(id) ON DELETE CASCADE
);

CREATE INDEX idx_scanner_executions_scan_id ON scanner_executions(scan_id);
CREATE INDEX idx_scanner_executions_scan_category ON scanner_executions(scan_id, category);

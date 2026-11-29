CREATE TABLE IF NOT EXISTS users (
                                     id UUID PRIMARY KEY,
                                     email VARCHAR(255) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
                             );

CREATE TABLE IF NOT EXISTS repositories (
                                            id UUID PRIMARY KEY,
                                            github_url VARCHAR(512) NOT NULL,
    owner VARCHAR(255) NOT NULL,
    name VARCHAR(255) NOT NULL,
    default_branch VARCHAR(100) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
                             );

CREATE TABLE IF NOT EXISTS scans (
                                     id UUID PRIMARY KEY,
                                     repository_id UUID NOT NULL,
                                     status VARCHAR(50) NOT NULL,
    started_at TIMESTAMP WITH TIME ZONE,
    completed_at TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
                             CONSTRAINT fk_scans_repository
                             FOREIGN KEY (repository_id)
    REFERENCES repositories(id)
                         ON DELETE CASCADE
    );

CREATE TABLE IF NOT EXISTS findings (
                                        id UUID PRIMARY KEY,
                                        scan_id UUID NOT NULL,
                                        category VARCHAR(50) NOT NULL,
    subtype VARCHAR(100),
    severity VARCHAR(50) NOT NULL,
    confidence INTEGER,
    file_path VARCHAR(1024),
    line_start INTEGER,
    line_end INTEGER,
    title VARCHAR(512) NOT NULL,
    description TEXT,
    impact TEXT,
    recommended_fix TEXT,
    evidence_snippet TEXT,
    detected_by VARCHAR(100),
    ai_reviewed BOOLEAN DEFAULT FALSE,
    ai_explanation TEXT,
    fingerprint VARCHAR(255) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
                             CONSTRAINT fk_findings_scan
                             FOREIGN KEY (scan_id)
    REFERENCES scans(id)
                         ON DELETE CASCADE
    );

CREATE INDEX IF NOT EXISTS idx_scans_repository_id ON scans(repository_id);
CREATE INDEX IF NOT EXISTS idx_scans_status ON scans(status);
CREATE INDEX IF NOT EXISTS idx_findings_scan_id ON findings(scan_id);
CREATE INDEX IF NOT EXISTS idx_findings_severity ON findings(severity);
CREATE INDEX IF NOT EXISTS idx_findings_fingerprint ON findings(fingerprint);
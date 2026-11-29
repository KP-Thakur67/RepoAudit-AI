package com.repoaudit.shared.entity;

import com.repoaudit.shared.enums.FindingCategory;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "scanner_executions", indexes = {
        @Index(name = "idx_scanner_executions_scan_id", columnList = "scan_id"),
        @Index(name = "idx_scanner_executions_scan_category", columnList = "scan_id, category")
})
public class ScannerExecution {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;
    @Column(name = "scan_id", nullable = false)
    private UUID scanId;
    @Column(name = "scanner_name", nullable = false, length = 100)
    private String scannerName;
    @Enumerated(EnumType.STRING)
    @Column(name = "category", nullable = false, length = 50)
    private FindingCategory category;
    @Column(name = "execution_status", nullable = false, length = 30)
    private String status;
    @Column(name = "finding_count", nullable = false)
    private int findingCount;
    @Column(name = "error_message", length = 500)
    private String errorMessage;
    @Column(name = "started_at")
    private Instant startedAt;
    @Column(name = "finished_at")
    private Instant finishedAt;
    @Column(name = "duration_ms", nullable = false)
    private long durationMs;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public UUID getScanId() { return scanId; }
    public void setScanId(UUID scanId) { this.scanId = scanId; }
    public String getScannerName() { return scannerName; }
    public void setScannerName(String scannerName) { this.scannerName = scannerName; }
    public FindingCategory getCategory() { return category; }
    public void setCategory(FindingCategory category) { this.category = category; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public int getFindingCount() { return findingCount; }
    public void setFindingCount(int findingCount) { this.findingCount = findingCount; }
    public String getErrorMessage() { return errorMessage; }
    public void setErrorMessage(String errorMessage) { this.errorMessage = errorMessage; }
    public Instant getStartedAt() { return startedAt; }
    public void setStartedAt(Instant startedAt) { this.startedAt = startedAt; }
    public Instant getFinishedAt() { return finishedAt; }
    public void setFinishedAt(Instant finishedAt) { this.finishedAt = finishedAt; }
    public long getDurationMs() { return durationMs; }
    public void setDurationMs(long durationMs) { this.durationMs = durationMs; }
}

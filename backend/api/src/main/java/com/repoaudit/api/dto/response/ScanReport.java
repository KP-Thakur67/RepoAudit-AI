package com.repoaudit.api.dto.response;

import com.repoaudit.shared.enums.ScanStatus;
import com.repoaudit.shared.enums.Severity;
import java.util.Map;

public record ScanReport(Integer overallScore, Map<String, CategoryScore> categoryScores,
                         int totalFindings, Map<Severity, Long> findingsBySeverity,
                         Map<String, Long> findingsByCategory,
                         Long scanDurationMs, java.util.List<ScannerCoverage> scannerCoverage,
                         ScanStatus scanStatus) {
    public record CategoryScore(Integer score, int weight, long findingCount, String status) {}
    @io.swagger.v3.oas.annotations.media.Schema(description = "Persisted scanner execution result; legacy scans infer successful runs from findings")
    public record ScannerCoverage(
            @io.swagger.v3.oas.annotations.media.Schema(description = "Scanner name") String scanner,
            @io.swagger.v3.oas.annotations.media.Schema(description = "RUNNING, SUCCESS, FAILED, TIMED_OUT, UNAVAILABLE, or SKIPPED") String status,
            @io.swagger.v3.oas.annotations.media.Schema(description = "Persisted finding count after deduplication and validation") long findingCount,
            @io.swagger.v3.oas.annotations.media.Schema(description = "Execution duration in milliseconds") Long durationMs,
            @io.swagger.v3.oas.annotations.media.Schema(description = "Sanitized error detail, capped at 500 characters") String errorMessage) {}
}

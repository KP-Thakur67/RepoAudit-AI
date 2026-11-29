package com.repoaudit.worker.scanner;

import com.repoaudit.shared.entity.Finding;

import java.util.List;

public record ScannerResult(
        String scannerName,
        ScannerExecutionStatus status,
        List<Finding> findings,
        String errorMessage,
        long executionTimeMs
) {
    public static ScannerResult success(String scannerName, List<Finding> findings, long durationMs) {
        return new ScannerResult(scannerName, ScannerExecutionStatus.SUCCESS, findings != null ? findings : List.of(), null, durationMs);
    }

    public static ScannerResult failure(String scannerName, String errorMessage, long durationMs) {
        return new ScannerResult(scannerName, ScannerExecutionStatus.FAILED, List.of(), errorMessage, durationMs);
    }

    public static ScannerResult timeout(String scannerName, String errorMessage, long durationMs) {
        return new ScannerResult(scannerName, ScannerExecutionStatus.TIMED_OUT, List.of(), errorMessage, durationMs);
    }

    public static ScannerResult unavailable(String scannerName, String reason) {
        return new ScannerResult(scannerName, ScannerExecutionStatus.UNAVAILABLE, List.of(), reason, 0L);
    }
}
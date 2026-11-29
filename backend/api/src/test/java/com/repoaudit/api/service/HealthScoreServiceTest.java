package com.repoaudit.api.service;

import com.repoaudit.shared.entity.Finding;
import com.repoaudit.shared.entity.Scan;
import com.repoaudit.shared.entity.ScannerExecution;
import com.repoaudit.shared.enums.FindingCategory;
import com.repoaudit.shared.enums.ScanStatus;
import com.repoaudit.shared.enums.Severity;
import com.repoaudit.shared.repository.FindingRepository;
import com.repoaudit.shared.repository.ScanRepository;
import com.repoaudit.shared.repository.ScannerExecutionRepository;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class HealthScoreServiceTest {
    private final ScanRepository scans = mock(ScanRepository.class);
    private final FindingRepository findings = mock(FindingRepository.class);
    private final ScannerExecutionRepository executions = mock(ScannerExecutionRepository.class);
    private final HealthScoreService service = new HealthScoreService(scans, findings, executions);
    private final UUID id = UUID.randomUUID();

    private ScanReportFixture report(Finding... values) {
        Scan scan = new Scan(UUID.randomUUID(), ScanStatus.COMPLETED);
        when(scans.findById(id)).thenReturn(Optional.of(scan));
        when(findings.findByScanIdOrderByCreatedAtDesc(id)).thenReturn(List.of(values));
        when(executions.findByScanIdOrderByScannerNameAsc(id)).thenReturn(List.of());
        var result = service.report(id);
        return new ScanReportFixture(result.overallScore(), result.categoryScores());
    }

    @Test void noFindingsHasNoScannedCategories() {
        var report = report();
        assertNull(report.score);
        assertEquals("NOT_SCANNED", report.categories.get("SECURITY").status());
    }

    @Test void diminishingLowFindingPenaltyIsDeterministic() {
        assertEquals(99, report(finding(FindingCategory.SECURITY, Severity.LOW)).score);
    }

    @Test void diminishingPenaltyNeverCollapsesFromRepeatedCriticals() {
        Finding[] many = new Finding[5];
        for (int i = 0; i < many.length; i++) many[i] = finding(FindingCategory.SECURITY, Severity.CRITICAL);
        assertEquals(75, report(many).categories.get("SECURITY").score());
    }

    @Test void oneCriticalHurtsMoreThanManyLowFindings() {
        Finding[] manyLow = new Finding[20];
        for (int i = 0; i < manyLow.length; i++) manyLow[i] = finding(FindingCategory.SECURITY, Severity.LOW);
        int lowScore = report(manyLow).categories.get("SECURITY").score();
        int criticalScore = report(finding(FindingCategory.SECURITY, Severity.CRITICAL)).categories.get("SECURITY").score();
        assertTrue(criticalScore < lowScore);
        assertEquals(87, criticalScore);
        assertEquals(99, lowScore);
    }


    @Test void reportUsesConfiguredWeightsAndRoundsWeightedPersistedCategoryScores() {
        when(scans.findById(id)).thenReturn(Optional.of(new Scan(UUID.randomUUID(), ScanStatus.COMPLETED)));
        List<Finding> rows = new java.util.ArrayList<>();
        for (int i = 0; i < 8; i++) {
            rows.add(finding(FindingCategory.DEPENDENCY, Severity.CRITICAL));
            rows.add(finding(FindingCategory.DEPENDENCY, Severity.HIGH));
            rows.add(finding(FindingCategory.DEPENDENCY, Severity.MEDIUM));
            rows.add(finding(FindingCategory.DEPENDENCY, Severity.LOW));
        }
        rows.add(finding(FindingCategory.STATIC_ANALYSIS, Severity.MEDIUM));
        rows.add(finding(FindingCategory.STATIC_ANALYSIS, Severity.MEDIUM));
        rows.add(finding(FindingCategory.STATIC_ANALYSIS, Severity.MEDIUM));
        rows.add(finding(FindingCategory.STATIC_ANALYSIS, Severity.LOW));
        rows.add(finding(FindingCategory.DOCUMENTATION, Severity.LOW));
        when(findings.findByScanIdOrderByCreatedAtDesc(id)).thenReturn(rows);
        when(executions.findByScanIdOrderByScannerNameAsc(id)).thenReturn(List.of(
                execution(FindingCategory.SECURITY, "SUCCESS"), execution(FindingCategory.DEPENDENCY, "SUCCESS"),
                execution(FindingCategory.STATIC_ANALYSIS, "SUCCESS"), execution(FindingCategory.DOCUMENTATION, "SUCCESS")));

        var result = service.report(id);
        assertEquals(100, result.categoryScores().get("SECURITY").score());
        assertEquals(61, result.categoryScores().get("DEPENDENCIES").score());
        assertEquals(96, result.categoryScores().get("CODE_QUALITY").score());
        assertEquals(99, result.categoryScores().get("DOCUMENTATION").score());
        assertEquals(40, result.categoryScores().get("SECURITY").weight());
        assertEquals(20, result.categoryScores().get("DEPENDENCIES").weight());
        assertEquals(25, result.categoryScores().get("CODE_QUALITY").weight());
        assertEquals(15, result.categoryScores().get("DOCUMENTATION").weight());
        assertEquals(91, result.overallScore());
    }

    @Test void scannedWeightsAreRenormalized() {
        assertEquals(99, report(finding(FindingCategory.STATIC_ANALYSIS, Severity.LOW)).score);
    }

    @Test void zeroFindingSuccessScoresCategoryAsPerfect() {
        when(scans.findById(id)).thenReturn(Optional.of(new Scan(UUID.randomUUID(), ScanStatus.COMPLETED)));
        when(findings.findByScanIdOrderByCreatedAtDesc(id)).thenReturn(List.of());
        when(executions.findByScanIdOrderByScannerNameAsc(id)).thenReturn(List.of(execution(FindingCategory.SECURITY, "SUCCESS")));
        var report = service.report(id);
        assertEquals(100, report.overallScore());
        assertEquals("SCANNED", report.categoryScores().get("SECURITY").status());
        assertEquals(0, report.categoryScores().get("SECURITY").findingCount());
    }

    @Test void failedCategoriesAreExcludedAndRemainingWeightsRenormalized() {
        when(scans.findById(id)).thenReturn(Optional.of(new Scan(UUID.randomUUID(), ScanStatus.COMPLETED)));
        when(findings.findByScanIdOrderByCreatedAtDesc(id)).thenReturn(List.of());
        when(executions.findByScanIdOrderByScannerNameAsc(id)).thenReturn(List.of(
                execution(FindingCategory.SECURITY, "SUCCESS"), execution(FindingCategory.DOCUMENTATION, "FAILED")));
        var report = service.report(id);
        assertEquals(100, report.overallScore());
        assertEquals("NOT_SCANNED", report.categoryScores().get("DOCUMENTATION").status());
    }

    @Test void allScannerFailuresProduceNullOverallScore() {
        when(scans.findById(id)).thenReturn(Optional.of(new Scan(UUID.randomUUID(), ScanStatus.COMPLETED)));
        when(findings.findByScanIdOrderByCreatedAtDesc(id)).thenReturn(List.of());
        when(executions.findByScanIdOrderByScannerNameAsc(id)).thenReturn(List.of(
                execution(FindingCategory.SECURITY, "FAILED"), execution(FindingCategory.DEPENDENCY, "TIMED_OUT")));
        assertNull(service.report(id).overallScore());
    }

    @Test void reportCoverageUsesPersistedExecutionDetails() {
        when(scans.findById(id)).thenReturn(Optional.of(new Scan(UUID.randomUUID(), ScanStatus.COMPLETED)));
        when(findings.findByScanIdOrderByCreatedAtDesc(id)).thenReturn(List.of());
        ScannerExecution failed = execution(FindingCategory.SECURITY, "FAILED");
        failed.setScannerName("Gitleaks"); failed.setDurationMs(321); failed.setErrorMessage("tool failed");
        when(executions.findByScanIdOrderByScannerNameAsc(id)).thenReturn(List.of(failed));
        var coverage = service.report(id).scannerCoverage().getFirst();
        assertEquals("FAILED", coverage.status());
        assertEquals(321L, coverage.durationMs());
        assertEquals("tool failed", coverage.errorMessage());
    }

    @Test void unknownScanIsRejected() {
        when(scans.findById(id)).thenReturn(Optional.empty());
        assertThrows(com.repoaudit.api.exception.ScanNotFoundException.class, () -> service.report(id));
    }

    private Finding finding(FindingCategory category, Severity severity) {
        Finding f = new Finding(); f.setCategory(category); f.setSeverity(severity); f.setScanner("test");
        return f;
    }
    private ScannerExecution execution(FindingCategory category, String status) {
        ScannerExecution execution = new ScannerExecution(); execution.setCategory(category); execution.setStatus(status);
        execution.setScannerName("test"); execution.setFindingCount(0); return execution;
    }
    private record ScanReportFixture(Integer score, java.util.Map<String, com.repoaudit.api.dto.response.ScanReport.CategoryScore> categories) {}
}

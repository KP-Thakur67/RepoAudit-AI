package com.repoaudit.api.service;

import com.repoaudit.api.dto.response.ScanReport;
import com.repoaudit.shared.entity.Finding;
import com.repoaudit.shared.entity.Scan;
import com.repoaudit.shared.entity.ScannerExecution;
import com.repoaudit.shared.enums.FindingCategory;
import com.repoaudit.shared.enums.ScanStatus;
import com.repoaudit.shared.enums.Severity;
import com.repoaudit.shared.repository.FindingRepository;
import com.repoaudit.shared.repository.ScanRepository;
import com.repoaudit.shared.repository.ScannerExecutionRepository;
import org.springframework.stereotype.Service;
import java.time.Duration;
import java.util.*;

@Service
public class HealthScoreService {
    private static final Map<String, Integer> WEIGHTS = weights();
    private static final Map<Severity, Integer> SEVERITY_WEIGHTS = Map.of(Severity.CRITICAL, 25, Severity.HIGH, 10, Severity.MEDIUM, 3, Severity.LOW, 1, Severity.INFO, 0);
    private final ScanRepository scans;
    private final FindingRepository findings;
    private final ScannerExecutionRepository executions;

    public HealthScoreService(ScanRepository scans, FindingRepository findings, ScannerExecutionRepository executions) {
        this.scans = scans; this.findings = findings; this.executions = executions;
    }

    public ScanReport report(UUID scanId) {
        Scan scan = scans.findById(scanId).orElseThrow(() -> new com.repoaudit.api.exception.ScanNotFoundException("Scan not found with id: " + scanId));
        List<Finding> all = findings.findByScanIdOrderByCreatedAtDesc(scanId);
        Map<String, List<Finding>> byGroup = new LinkedHashMap<>();
        WEIGHTS.keySet().forEach(k -> byGroup.put(k, new ArrayList<>()));
        for (Finding f : all) { String group = group(f.getCategory()); if (group != null) byGroup.get(group).add(f); }

        List<ScannerExecution> records = executions.findByScanIdOrderByScannerNameAsc(scanId);
        boolean legacy = records.isEmpty();
        List<ScanReport.ScannerCoverage> coverage;
        if (legacy) {
            Map<String, Long> byScanner = new TreeMap<>();
            all.stream().filter(f -> f.getScanner() != null).forEach(f -> byScanner.merge(f.getScanner(), 1L, Long::sum));
            coverage = byScanner.entrySet().stream().map(e -> new ScanReport.ScannerCoverage(e.getKey(), "SUCCESS", e.getValue(), null, null)).toList();
        } else {
            coverage = records.stream().map(e -> new ScanReport.ScannerCoverage(e.getScannerName(), e.getStatus(),
                    e.getFindingCount(), e.getDurationMs(), e.getErrorMessage())).toList();
        }
        Set<String> scannedGroups = new HashSet<>();
        if (legacy) {
            for (Finding f : all) { String group = group(f.getCategory()); if (group != null) scannedGroups.add(group); }
        } else {
            records.stream().filter(e -> "SUCCESS".equals(e.getStatus()))
                    .map(ScannerExecution::getCategory).map(this::group).filter(Objects::nonNull).forEach(scannedGroups::add);
        }
        Map<String, ScanReport.CategoryScore> scores = new LinkedHashMap<>();
        int scannedWeight = 0; double weighted = 0;
        for (String key : WEIGHTS.keySet()) {
            List<Finding> groupFindings = byGroup.get(key);
            boolean scanned = scannedGroups.contains(key);
            int score = categoryScore(groupFindings);
            scores.put(key, new ScanReport.CategoryScore(scanned ? score : null, WEIGHTS.get(key), groupFindings.size(), scanned ? "SCANNED" : "NOT_SCANNED"));
            if (scanned) { scannedWeight += WEIGHTS.get(key); weighted += score * WEIGHTS.get(key); }
        }
        Integer overall = scannedWeight == 0 ? null : (int) Math.round(weighted / scannedWeight);
        Map<Severity, Long> severity = new EnumMap<>(Severity.class);
        for (Severity s : Severity.values()) severity.put(s, all.stream().filter(f -> f.getSeverity() == s).count());
        Map<String, Long> categories = new TreeMap<>();
        for (FindingCategory c : FindingCategory.values()) categories.put(c.name(), all.stream().filter(f -> f.getCategory() == c).count());
        Long duration = scan.getStartedAt() == null ? null : Duration.between(scan.getStartedAt(), scan.getCompletedAt() == null ? java.time.Instant.now() : scan.getCompletedAt()).toMillis();
        return new ScanReport(overall, scores, all.size(), severity, categories,
                duration, coverage, scan.getStatus());
    }

    /**
     * For each severity with count n, subtract weight * (1 - 0.5^n) points.
     * This halves the marginal penalty for each additional finding of that severity
     * and caps each severity's total loss at its weight. The final score is floored to an integer.
     */
    static int categoryScore(List<Finding> groupFindings) {
        Map<Severity, Long> counts = new EnumMap<>(Severity.class);
        groupFindings.stream().filter(f -> f.getSeverity() != null)
                .forEach(f -> counts.merge(f.getSeverity(), 1L, Long::sum));
        double penalty = 0;
        for (Map.Entry<Severity, Integer> entry : SEVERITY_WEIGHTS.entrySet()) {
            long count = counts.getOrDefault(entry.getKey(), 0L);
            if (count > 0) penalty += entry.getValue() * (1.0 - Math.pow(0.5, count));
        }
        return Math.max(0, (int) Math.floor(100.0 - penalty));
    }

    private String group(FindingCategory category) {
        if (category == null) return null;
        return switch (category) { case SECURITY -> "SECURITY"; case DEPENDENCY -> "DEPENDENCIES"; case STATIC_ANALYSIS -> "CODE_QUALITY"; case DOCUMENTATION -> "DOCUMENTATION"; };
    }

    private static Map<String, Integer> weights() {
        Map<String, Integer> weights = new LinkedHashMap<>();
        weights.put("SECURITY", 40); weights.put("DEPENDENCIES", 20);
        weights.put("CODE_QUALITY", 25); weights.put("DOCUMENTATION", 15);
        return Collections.unmodifiableMap(weights);
    }
}

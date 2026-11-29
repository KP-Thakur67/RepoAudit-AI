package com.repoaudit.worker.service;

import com.repoaudit.shared.entity.Finding;
import com.repoaudit.shared.entity.Repository;
import com.repoaudit.shared.entity.Scan;
import com.repoaudit.shared.entity.ScannerExecution;
import com.repoaudit.shared.enums.FindingCategory;
import com.repoaudit.shared.enums.ScanStatus;
import com.repoaudit.shared.repository.FindingRepository;
import com.repoaudit.shared.repository.RepositoryRepository;
import com.repoaudit.shared.repository.ScanRepository;
import com.repoaudit.shared.repository.ScannerExecutionRepository;
import com.repoaudit.worker.config.ScannerProperties;
import com.repoaudit.worker.sandbox.GitHubRepositoryService;
import com.repoaudit.worker.sandbox.SandboxManager;
import com.repoaudit.worker.sandbox.SandboxWorkspace;
import com.repoaudit.worker.scanner.Scanner;
import com.repoaudit.worker.scanner.ScannerExecutionStatus;
import com.repoaudit.worker.scanner.ScannerFindingDeduplicator;
import com.repoaudit.worker.scanner.ScannerResult;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.UUID;

@Service
public class ScanWorkerService {

    private static final Logger log =
            LoggerFactory.getLogger(ScanWorkerService.class);

    private final ScanRepository scanRepository;
    private final RepositoryRepository repositoryRepository;
    private final FindingRepository findingRepository;
    private final ScannerExecutionRepository scannerExecutionRepository;
    private final SandboxManager sandboxManager;
    private final GitHubRepositoryService gitHubRepositoryService;
    private final ScannerProperties scannerProperties;
    private final ScannerFindingDeduplicator scannerFindingDeduplicator;
    private final List<Scanner> scanners;

    private ExecutorService scannerExecutor;

    public ScanWorkerService(
            ScanRepository scanRepository,
            RepositoryRepository repositoryRepository,
            FindingRepository findingRepository,
            ScannerExecutionRepository scannerExecutionRepository,
            SandboxManager sandboxManager,
            GitHubRepositoryService gitHubRepositoryService,
            ScannerProperties scannerProperties,
            ScannerFindingDeduplicator scannerFindingDeduplicator,
            List<Scanner> scanners) {

        this.scanRepository = scanRepository;
        this.repositoryRepository = repositoryRepository;
        this.findingRepository = findingRepository;
        this.scannerExecutionRepository = scannerExecutionRepository;
        this.sandboxManager = sandboxManager;
        this.gitHubRepositoryService = gitHubRepositoryService;
        this.scannerProperties = scannerProperties;
        this.scannerFindingDeduplicator =
                scannerFindingDeduplicator;
        this.scanners = scanners;
    }

    @PostConstruct
    void initialize() {

        int parallelism =
                Math.max(
                        1,
                        scannerProperties.getParallelism()
                );

        scannerExecutor =
                Executors.newFixedThreadPool(
                        parallelism
                );

        log.info(
                "Scan worker initialized with scanner parallelism={}",
                parallelism
        );
    }

    @PreDestroy
    void shutdown() {

        if (scannerExecutor == null) {
            return;
        }

        scannerExecutor.shutdown();

        try {

            if (!scannerExecutor.awaitTermination(
                    10,
                    TimeUnit.SECONDS)) {

                scannerExecutor.shutdownNow();
            }

        } catch (InterruptedException exception) {

            scannerExecutor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    @Transactional
    public void processScan(UUID scanId) {

        Scan scan =
                scanRepository.findById(scanId)
                        .orElseThrow(
                                () -> new IllegalArgumentException(
                                        "Scan not found: " + scanId
                                )
                        );

        if (scan.getStatus() == ScanStatus.COMPLETED) {

            log.info(
                    "Skipping already completed scanId={}",
                    scanId
            );

            return;
        }

        if (scan.getStatus() == ScanStatus.FAILED) {

            log.info(
                    "Skipping already failed scanId={}",
                    scanId
            );

            return;
        }

        Repository repository =
                repositoryRepository.findById(
                                scan.getRepositoryId()
                        )
                        .orElseThrow(
                                () -> new IllegalArgumentException(
                                        "Repository not found: "
                                                + scan.getRepositoryId()
                                )
                        );

        SandboxWorkspace workspace = null;
        List<Scanner> applicableScanners = selectScanners();
        boolean scannersStarted = false;

        try {

            markRunning(scan);
            recordSkippedScanners(scan, applicableScanners);

            workspace =
                    sandboxManager.createWorkspace(
                            scanId.toString()
                    );

            gitHubRepositoryService.cloneRepository(
                    workspace,
                    repository.getGithubUrl()
            );
            Path repositoryPath =
                    workspace.getRepositoryPath();

            if (!Files.isDirectory(repositoryPath)) {

                throw new IllegalStateException(
                        "Repository directory was not created: "
                                + repositoryPath
                );
            }

            scannersStarted = true;
            List<Finding> findings =
                    executeScanners(
                            workspace,
                            scan,
                            applicableScanners
                    );

            findings =
                    scannerFindingDeduplicator.deduplicate(
                            findings
                    );

            List<Finding> persistedFindings = persistFindings(findings);
            updateExecutionFindingCounts(scanId, persistedFindings);

            String message =
                    buildCompletionMessage(findings);

            markCompleted(
                    scan,
                    message
            );

        } catch (Exception exception) {

            if (!scannersStarted) recordUnstartedScanners(scan, applicableScanners, "Repository preparation failed");

            log.error(
                    "Scan failed for scanId={}",
                    scanId,
                    exception
            );

            markFailed(
                    scan,
                    safeMessage(exception)
            );

        } finally {

            if (workspace != null) {

                try {

                    sandboxManager.cleanupWorkspace(
                            workspace
                    );

                } catch (Exception cleanupException) {

                    log.warn(
                            "Failed to cleanup workspace for scanId={}",
                            scanId,
                            cleanupException
                    );
                }
            }
        }
    }

    private void markRunning(Scan scan) {

        scan.setStatus(
                ScanStatus.RUNNING
        );

        scan.setStartedAt(
                Instant.now()
        );

        scan.setCompletedAt(
                null
        );

        scan.setErrorMessage(
                null
        );

        scanRepository.save(scan);
    }

    private void markCompleted(
            Scan scan,
            String message) {

        scan.setStatus(
                ScanStatus.COMPLETED
        );

        scan.setCompletedAt(
                Instant.now()
        );

        scan.setErrorMessage(
                message
        );

        scanRepository.save(scan);
    }

    private void markFailed(
            Scan scan,
            String message) {

        scan.setStatus(
                ScanStatus.FAILED
        );

        scan.setCompletedAt(
                Instant.now()
        );

        scan.setErrorMessage(
                message
        );

        scanRepository.save(scan);
    }

    private List<Scanner> selectScanners() {

        List<Scanner> selected =
                new ArrayList<>();

        for (Scanner scanner : scanners) {

            if (isScannerEnabled(
                    scanner.getName()
            )) {

                selected.add(scanner);
            }
        }

        return selected;
    }

    private void recordSkippedScanners(Scan scan, List<Scanner> selected) {
        for (Scanner scanner : scanners) {
            if (selected.contains(scanner)) continue;
            ScannerExecution execution = newExecution(scan, scanner, "SKIPPED");
            execution.setErrorMessage("Scanner disabled by configuration");
            execution.setFinishedAt(execution.getStartedAt());
            scannerExecutionRepository.save(execution);
        }
    }

    private void recordUnstartedScanners(Scan scan, List<Scanner> selected, String reason) {
        for (Scanner scanner : selected) {
            ScannerExecution execution = newExecution(scan, scanner, "SKIPPED");
            execution.setErrorMessage(reason);
            execution.setFinishedAt(execution.getStartedAt());
            scannerExecutionRepository.save(execution);
        }
    }

    private boolean isScannerEnabled(
            String scannerName) {

        if (scannerName == null
                || scannerName.isBlank()) {

            return true;
        }

        return switch (
                scannerName.toLowerCase()
                ) {

            case "gitleaks" ->
                    scannerProperties
                            .getGitleaks()
                            .isEnabled();

            case "osv",
                 "osv-scanner" ->
                    scannerProperties
                            .getOsv()
                            .isEnabled();

            case "semgrep" ->
                    scannerProperties
                            .getSemgrep()
                            .isEnabled();

            case "eslint" ->
                    scannerProperties
                            .getEslint()
                            .isEnabled();

            case "spotbugs" ->
                    scannerProperties
                            .getSpotbugs()
                            .isEnabled();

            case "pmd" ->
                    scannerProperties
                            .getPmd()
                            .isEnabled();

            case "ruff" ->
                    scannerProperties
                            .getRuff()
                            .isEnabled();

            default -> true;
        };
    }

    private List<Finding> executeScanners(
            SandboxWorkspace workspace,
            Scan scan,
            List<Scanner> selectedScanners) {

        if (selectedScanners.isEmpty()) {
            return List.of();
        }

        List<Future<ScannerResult>> futures =
                new ArrayList<>();

        for (Scanner scanner :
                selectedScanners) {
            try {
                futures.add(scannerExecutor.submit(
                            () -> runScanner(
                                    scanner,
                                    workspace,
                                    scan
                            )
                    ));
            } catch (RuntimeException exception) {
                long now = System.nanoTime();
                ScannerExecution execution = newExecution(scan, scanner, "FAILED");
                execution.setFinishedAt(Instant.now());
                execution.setDurationMs(elapsedMillis(now));
                execution.setErrorMessage(sanitizeError(safeMessage(exception)));
                scannerExecutionRepository.save(execution);
                futures.add(java.util.concurrent.CompletableFuture.completedFuture(
                        ScannerResult.failure(scanner.getName(), safeMessage(exception), elapsedMillis(now))));
            }
        }

        List<Finding> findings =
                new ArrayList<>();

        for (Future<ScannerResult> future :
                futures) {

            try {

                ScannerResult result =
                        future.get();

                if (result == null) {
                    continue;
                }

                if (result.status()
                        == ScannerExecutionStatus.SUCCESS
                        || result.status()
                        == ScannerExecutionStatus.FAILED
                        || result.status()
                        == ScannerExecutionStatus.TIMED_OUT) {

                    if (result.findings() != null) {

                        findings.addAll(
                                result.findings()
                        );
                    }
                }

            } catch (Exception exception) {

                log.warn(
                        "Scanner execution failed",
                        exception
                );
            }
        }

        List<ScannerExecution> unfinished = scannerExecutionRepository.findByScanIdOrderByScannerNameAsc(scan.getId());
        for (ScannerExecution execution : unfinished) {
            if ("RUNNING".equals(execution.getStatus())) {
                execution.setStatus("FAILED");
                execution.setErrorMessage("Scanner execution did not return a result");
                execution.setFinishedAt(Instant.now());
                execution.setDurationMs(execution.getStartedAt() == null ? 0 : elapsedSince(execution.getStartedAt()));
                scannerExecutionRepository.save(execution);
            }
        }

        return findings;
    }

    private ScannerResult runScanner(
            Scanner scanner,
            SandboxWorkspace workspace,
            Scan scan) {

        long started =
                System.nanoTime();
        ScannerExecution execution = scannerExecutionRepository.save(newExecution(scan, scanner, "RUNNING"));

        try {

            log.info(
                    "Starting scanner={} scanId={}",
                    scanner.getName(),
                    scan.getId()
            );

            ScannerResult result =
                    scanner.scan(
                            workspace,
                            scan
                    );

            long duration =
                    elapsedMillis(started);

            if (result == null) {

                log.warn(
                        "Scanner returned null result scanner={} scanId={}",
                        scanner.getName(),
                        scan.getId()
                );

                ScannerResult failed = ScannerResult.failure(
                        scanner.getName(),
                        "Scanner returned null result",
                        duration
                );
                finishExecution(execution, failed, duration);
                return failed;
            }

            log.info(
                    "Scanner completed scanner={} scanId={} status={} findings={} durationMs={}",
                    scanner.getName(),
                    scan.getId(),
                    result.status(),
                    result.findings() == null
                            ? 0
                            : result.findings().size(),
                    duration
            );

            finishExecution(execution, result, duration);
            return result;

        } catch (Exception exception) {

            long duration =
                    elapsedMillis(started);

            log.warn(
                    "Scanner failed scanner={} scanId={} durationMs={} reason={}",
                    scanner.getName(),
                    scan.getId(),
                    duration,
                    safeMessage(exception)
            );

            ScannerResult failed = ScannerResult.failure(
                    scanner.getName(),
                    safeMessage(exception),
                    duration
            );
            finishExecution(execution, failed, duration);
            return failed;
        }
    }

    private ScannerExecution newExecution(Scan scan, Scanner scanner, String status) {
        ScannerExecution execution = scannerExecutionRepository
                .findByScanIdAndScannerName(scan.getId(), scanner.getName())
                .orElseGet(ScannerExecution::new);
        execution.setScanId(scan.getId()); execution.setScannerName(scanner.getName());
        execution.setCategory(categoryForScanner(scanner.getName())); execution.setStatus(status);
        execution.setStartedAt(Instant.now()); execution.setFindingCount(0); execution.setDurationMs(0);
        return execution;
    }

    private FindingCategory categoryForScanner(String name) {
        if (name == null) return FindingCategory.STATIC_ANALYSIS;
        return switch (name.trim().toLowerCase()) {
            case "gitleaks", "semgrep", "secret-scan", "secrets" -> FindingCategory.SECURITY;
            case "osv", "osv-scanner" -> FindingCategory.DEPENDENCY;
            case "documentation", "documentation-scanner" -> FindingCategory.DOCUMENTATION;
            default -> FindingCategory.STATIC_ANALYSIS;
        };
    }

    private void finishExecution(ScannerExecution execution, ScannerResult result, long elapsedMs) {
        execution.setStatus(result.status().name()); execution.setFinishedAt(Instant.now());
        execution.setDurationMs(Math.max(0, elapsedMs));
        execution.setErrorMessage(sanitizeError(result.errorMessage()));
        execution.setFindingCount(result.findings() == null ? 0 : result.findings().size());
        scannerExecutionRepository.save(execution);
    }

    private String sanitizeError(String value) {
        if (value == null || value.isBlank()) return null;
        String safe = value.replaceAll("(?i)([A-Z]:\\\\[^\\s,;]+|/(?:workspace|tmp|var/tmp|home|Users|root|app|repo|mnt)/[^\\s,;]+)", "[path]")
                .replaceAll("(?i)(api[_-]?key|token|password|secret|authorization)\\s*[:=]\\s*[^\\s,;]+", "$1=[redacted]")
                .replaceAll("(?i)Bearer\\s+[^\\s,;]+", "Bearer [redacted]")
                .replaceAll("\\b(?:gh[pousr]_[A-Za-z0-9_]{20,}|github_pat_[A-Za-z0-9_]{20,}|AIza[A-Za-z0-9_-]{30,})\\b", "[redacted]");
        return safe.length() > 500 ? safe.substring(0, 500) : safe;
    }

    private void updateExecutionFindingCounts(UUID scanId, List<Finding> persistedFindings) {
        java.util.Map<String, Integer> counts = new java.util.HashMap<>();
        for (Finding finding : persistedFindings) if (finding.getScanner() != null) counts.merge(finding.getScanner().toLowerCase(), 1, Integer::sum);
        List<ScannerExecution> records = scannerExecutionRepository.findByScanIdOrderByScannerNameAsc(scanId);
        records.forEach(record -> record.setFindingCount(counts.getOrDefault(record.getScannerName().toLowerCase(), 0)));
        scannerExecutionRepository.saveAll(records);
    }

    private List<Finding> persistFindings(
            List<Finding> findings) {

        if (findings == null
                || findings.isEmpty()) {

            return List.of();
        }

        List<Finding> valid =
                findings.stream()
                        .filter(
                                finding ->
                                        finding != null
                        )
                        .filter(
                                finding ->
                                        finding.getScanId()
                                                != null
                        )
                        .filter(
                                finding ->
                                        finding.getFingerprint()
                                                != null
                                                && !finding
                                                .getFingerprint()
                                                .isBlank()
                        )
                        .toList();

        if (!valid.isEmpty()) {

            return findingRepository.saveAll(
                    valid
            );
        }
        return List.of();
    }

    private String buildCompletionMessage(List<Finding> findings) {

        int security =
                countCategory(
                        findings,
                        FindingCategory.SECURITY
                );

        int dependency =
                countCategory(
                        findings,
                        FindingCategory.DEPENDENCY
                );

        int staticAnalysis =
                countCategory(
                        findings,
                        FindingCategory.STATIC_ANALYSIS
                );

        int documentation =
                countCategory(
                        findings,
                        FindingCategory.DOCUMENTATION
                );

        StringBuilder message =
                new StringBuilder();

        message.append(
                "Scan completed. Findings: "
        ).append(
                findings.size()
        );

        message.append(
                ". Security="
        ).append(
                security
        );

        message.append(
                ", Dependency="
        ).append(
                dependency
        );

        message.append(
                ", StaticAnalysis="
        ).append(
                staticAnalysis
        );

        message.append(
                ", Documentation="
        ).append(
                documentation
        );

        return message.toString();
    }

    private int countCategory(
            List<Finding> findings,
            FindingCategory category) {

        if (findings == null) {
            return 0;
        }

        int count = 0;

        for (Finding finding : findings) {

            if (finding != null
                    && finding.getCategory()
                    == category) {

                count++;
            }
        }

        return count;
    }

    private long elapsedMillis(
            long started) {

        return (
                System.nanoTime()
                        - started
        ) / 1_000_000;
    }

    private long elapsedSince(Instant started) {
        return Math.max(0, java.time.Duration.between(started, Instant.now()).toMillis());
    }

    private String safeMessage(
            Throwable throwable) {

        if (throwable == null) {
            return "Unknown error";
        }

        String message =
                throwable.getMessage();

        if (message == null
                || message.isBlank()) {

            return throwable
                    .getClass()
                    .getSimpleName();
        }

        return message.length() > 2000
                ? message.substring(0, 2000)
                : message;
    }
}

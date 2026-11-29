package com.repoaudit.worker.service;

import com.repoaudit.shared.entity.Finding;
import com.repoaudit.shared.entity.Repository;
import com.repoaudit.shared.entity.Scan;
import com.repoaudit.shared.entity.ScannerExecution;
import com.repoaudit.shared.enums.FindingCategory;
import com.repoaudit.shared.enums.ScanStatus;
import com.repoaudit.shared.enums.Severity;
import com.repoaudit.shared.repository.FindingRepository;
import com.repoaudit.shared.repository.RepositoryRepository;
import com.repoaudit.shared.repository.ScanRepository;
import com.repoaudit.shared.repository.ScannerExecutionRepository;
import com.repoaudit.worker.config.ScannerProperties;
import com.repoaudit.worker.scanner.Scanner;
import com.repoaudit.worker.scanner.ScannerFindingDeduplicator;
import com.repoaudit.worker.scanner.ScannerResult;
import com.repoaudit.worker.sandbox.GitHubRepositoryService;
import com.repoaudit.worker.sandbox.SandboxException;
import com.repoaudit.worker.sandbox.SandboxManager;
import com.repoaudit.worker.sandbox.SandboxWorkspace;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.junit.jupiter.api.Assertions.assertFalse;

class ScanWorkerServiceTest {

    private ScanRepository scanRepository;
    private FindingRepository findingRepository;
    private ScannerExecutionRepository scannerExecutionRepository;
    private RepositoryRepository repositoryRepository;
    private SandboxManager sandboxManager;
    private GitHubRepositoryService gitHubRepositoryService;
    private ScannerFindingDeduplicator deduplicator;
    private Scanner gitleaksScanner;
    private Scanner osvScanner;
    private ScannerProperties scannerProperties;
    private ScanWorkerService service;

    @BeforeEach
    void setUp() {

        scanRepository =
                mock(ScanRepository.class);

        findingRepository =
                mock(FindingRepository.class);
        scannerExecutionRepository = mock(ScannerExecutionRepository.class);
        when(scannerExecutionRepository.save(any(ScannerExecution.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(scannerExecutionRepository.saveAll(any()))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(scannerExecutionRepository.findByScanIdOrderByScannerNameAsc(any()))
                .thenReturn(new java.util.ArrayList<>());

        repositoryRepository =
                mock(RepositoryRepository.class);

        sandboxManager =
                mock(SandboxManager.class);

        gitHubRepositoryService =
                mock(GitHubRepositoryService.class);

        deduplicator =
                mock(ScannerFindingDeduplicator.class);

gitleaksScanner =
                mock(Scanner.class);

        osvScanner =
                mock(Scanner.class);

        scannerProperties =
                new ScannerProperties();

when(
                gitleaksScanner.getName()
        ).thenReturn("Gitleaks");

        when(
                osvScanner.getName()
        ).thenReturn("OSV-Scanner");

        service =
                new ScanWorkerService(
                        scanRepository,
                        repositoryRepository,
                        findingRepository,
                        scannerExecutionRepository,
                        sandboxManager,
                        gitHubRepositoryService,
                        scannerProperties,
                        deduplicator,
                        List.of(
                                gitleaksScanner,
                                osvScanner
                        )
                );

        service.initialize();
    }

    @Test
    void scannersExecuteAndPersistFindings(
            @TempDir Path tempDir)
            throws IOException {

        UUID scanId =
                UUID.randomUUID();

        Scan scan =
                createScan(scanId);

        when(
                scanRepository.findById(scanId)
        ).thenReturn(
                Optional.of(scan)
        );

        Repository repository =
                createRepository();

        when(
                repositoryRepository.findById(
                        scan.getRepositoryId()
                )
        ).thenReturn(
                Optional.of(repository)
        );

        SandboxWorkspace workspace =
                new SandboxWorkspace(
                        scanId.toString(),
                        "workspace-1",
                        tempDir,
                        tempDir.resolve("repo"),
                        "container-1"
                );

        when(
                sandboxManager.createWorkspace(
                        scanId.toString()
                )
        ).thenReturn(workspace);

        Files.createDirectories(
                workspace.getRepositoryPath()
        );

        Finding finding =
                createFinding(scanId);

        when(
                gitleaksScanner.scan(
                        any(SandboxWorkspace.class),
                        any(Scan.class)
                )
        ).thenReturn(
                ScannerResult.success(
                        "Gitleaks",
                        List.of(finding),
                        10L
                )
        );

        when(
                osvScanner.scan(
                        any(SandboxWorkspace.class),
                        any(Scan.class)
                )
        ).thenReturn(
                ScannerResult.success(
                        "OSV-Scanner",
                        List.of(),
                        10L
                )
        );

        when(
                deduplicator.deduplicate(
                        any()
                )
        ).thenReturn(
                List.of(finding)
        );

        service.processScan(scanId);

        verify(
                findingRepository
        ).saveAll(
                any()
        );

        verify(
                sandboxManager
        ).cleanupWorkspace(
                workspace
        );
    }

    @Test
    void scannerFailureDoesNotFailEntireScan(
            @TempDir Path tempDir)
            throws IOException {

        UUID scanId =
                UUID.randomUUID();

        Scan scan =
                createScan(scanId);

        when(
                scanRepository.findById(scanId)
        ).thenReturn(
                Optional.of(scan)
        );

        Repository repository =
                createRepository();

        when(
                repositoryRepository.findById(
                        scan.getRepositoryId()
                )
        ).thenReturn(
                Optional.of(repository)
        );

        SandboxWorkspace workspace =
                new SandboxWorkspace(
                        scanId.toString(),
                        "workspace-1",
                        tempDir,
                        tempDir.resolve("repo"),
                        "container-1"
                );

        when(
                sandboxManager.createWorkspace(
                        scanId.toString()
                )
        ).thenReturn(workspace);

        Files.createDirectories(
                workspace.getRepositoryPath()
        );

        when(
                gitleaksScanner.scan(
                        any(SandboxWorkspace.class),
                        any(Scan.class)
                )
        ).thenThrow(
                new RuntimeException(
                        "scanner failed"
                )
        );

        when(
                osvScanner.scan(
                        any(SandboxWorkspace.class),
                        any(Scan.class)
                )
        ).thenReturn(
                ScannerResult.success(
                        "OSV-Scanner",
                        List.of(),
                        10L
                )
        );

        when(
                deduplicator.deduplicate(
                        any()
                )
        ).thenReturn(
                List.of()
        );

        service.processScan(scanId);

        verify(
                scanRepository,
                times(2)
        ).save(
                any(Scan.class)
        );

        assertEquals(
                ScanStatus.COMPLETED,
                scan.getStatus()
        );
    }

    @Test
    void cleanupHappensWhenCloneFails(
            @TempDir Path tempDir) {

        UUID scanId =
                UUID.randomUUID();

        Scan scan =
                createScan(scanId);

        when(
                scanRepository.findById(scanId)
        ).thenReturn(
                Optional.of(scan)
        );

        Repository repository =
                createRepository();

        when(
                repositoryRepository.findById(
                        scan.getRepositoryId()
                )
        ).thenReturn(
                Optional.of(repository)
        );

        SandboxWorkspace workspace =
                new SandboxWorkspace(
                        scanId.toString(),
                        "workspace-1",
                        tempDir,
                        tempDir.resolve("repo"),
                        "container-1"
                );

        when(
                sandboxManager.createWorkspace(
                        scanId.toString()
                )
        ).thenReturn(workspace);

        doThrow(
                new SandboxException(
                        "Clone failed"
                )
        ).when(
                gitHubRepositoryService
        ).cloneRepository(
                any(SandboxWorkspace.class),
                any(String.class)
        );

        service.processScan(scanId);

        verify(
                sandboxManager
        ).cleanupWorkspace(
                workspace
        );

        verify(
                gitleaksScanner,
                never()
        ).scan(
                any(SandboxWorkspace.class),
                any(Scan.class)
        );

        verify(
                osvScanner,
                never()
        ).scan(
                any(SandboxWorkspace.class),
                any(Scan.class)
        );

        assertEquals(
                ScanStatus.FAILED,
                scan.getStatus()
        );
    }

    @Test
    void completedScanIsSkipped(
            @TempDir Path tempDir) {

        UUID scanId =
                UUID.randomUUID();

        Scan scan =
                createScan(scanId);

        scan.setStatus(
                ScanStatus.COMPLETED
        );

        when(
                scanRepository.findById(scanId)
        ).thenReturn(
                Optional.of(scan)
        );

        service.processScan(scanId);

        verify(
                sandboxManager,
                never()
        ).createWorkspace(any());

        verify(
                gitHubRepositoryService,
                never()
        ).cloneRepository(
                any(SandboxWorkspace.class),
                any(String.class)
        );
    }

    @Test
    void failedScanIsSkipped(
            @TempDir Path tempDir) {

        UUID scanId =
                UUID.randomUUID();

        Scan scan =
                createScan(scanId);

        scan.setStatus(
                ScanStatus.FAILED
        );

        when(
                scanRepository.findById(scanId)
        ).thenReturn(
                Optional.of(scan)
        );

        service.processScan(scanId);

        verify(
                sandboxManager,
                never()
        ).createWorkspace(any());
    }

    @Test
    void scanCompletesWithNoFindings(
            @TempDir Path tempDir)
            throws IOException {

        UUID scanId =
                UUID.randomUUID();

        Scan scan =
                createScan(scanId);

        when(
                scanRepository.findById(scanId)
        ).thenReturn(
                Optional.of(scan)
        );

        Repository repository =
                createRepository();

        when(
                repositoryRepository.findById(
                        scan.getRepositoryId()
                )
        ).thenReturn(
                Optional.of(repository)
        );

        SandboxWorkspace workspace =
                new SandboxWorkspace(
                        scanId.toString(),
                        "workspace-1",
                        tempDir,
                        tempDir.resolve("repo"),
                        "container-1"
                );

        when(
                sandboxManager.createWorkspace(
                        scanId.toString()
                )
        ).thenReturn(workspace);

        Files.createDirectories(
                workspace.getRepositoryPath()
        );

        when(
                gitleaksScanner.scan(
                        any(SandboxWorkspace.class),
                        any(Scan.class)
                )
        ).thenReturn(
                ScannerResult.success(
                        "Gitleaks",
                        List.of(),
                        10L
                )
        );

        when(
                osvScanner.scan(
                        any(SandboxWorkspace.class),
                        any(Scan.class)
                )
        ).thenReturn(
                ScannerResult.success(
                        "OSV-Scanner",
                        List.of(),
                        10L
                )
        );

        when(
                deduplicator.deduplicate(any())
        ).thenReturn(
                List.of()
        );

        service.processScan(scanId);

        assertEquals(
                ScanStatus.COMPLETED,
                scan.getStatus()
        );

        assertTrue(
                scan.getErrorMessage()
                        .contains(
                                "Findings: 0"
                        )
        );
    }

    @Test
    void executionRowsCoverZeroFindingsAndSkippedScanner(@TempDir Path tempDir) throws IOException {
        scannerProperties.getGitleaks().setEnabled(false);
        List<ScannerExecution> rows = processWithResults(tempDir,
                ScannerResult.success("Gitleaks", List.of(), 9),
                ScannerResult.success("OSV-Scanner", List.of(), 12));
        ScannerExecution skipped = latest(rows, "Gitleaks");
        ScannerExecution success = latest(rows, "OSV-Scanner");
        assertEquals("SKIPPED", skipped.getStatus());
        assertEquals("SUCCESS", success.getStatus());
        assertEquals(0, success.getFindingCount());
        assertEquals(0, success.getErrorMessage() == null ? 0 : 1);
    }

    @Test
    void executionRowsPersistPartialFailuresTimeoutAndSanitizedErrors(@TempDir Path tempDir) throws IOException {
        List<ScannerExecution> rows = processWithResults(tempDir,
                ScannerResult.failure("Gitleaks", "token=abc D:\\repo\\secret.txt", 4),
                ScannerResult.timeout("OSV-Scanner", "timed out", 8));
        ScannerExecution failed = latest(rows, "Gitleaks");
        assertEquals("FAILED", failed.getStatus());
        assertEquals("TIMED_OUT", latest(rows, "OSV-Scanner").getStatus());
        assertFalse(failed.getErrorMessage().contains("D:\\repo\\secret.txt"));
        assertFalse(failed.getErrorMessage().contains("token=abc"));
        assertTrue(failed.getErrorMessage().length() <= 500);
    }

    @Test
    void unavailableIsRecordedSeparatelyFromSkipped(@TempDir Path tempDir) throws IOException {
        List<ScannerExecution> rows = processWithResults(tempDir,
                ScannerResult.unavailable("Gitleaks", "scanner image unavailable"),
                ScannerResult.success("OSV-Scanner", List.of(), 1));
        assertEquals("UNAVAILABLE", latest(rows, "Gitleaks").getStatus());
        assertEquals("SUCCESS", latest(rows, "OSV-Scanner").getStatus());
    }

    private List<ScannerExecution> processWithResults(Path tempDir, ScannerResult gitleaks, ScannerResult osv)
            throws IOException {
        UUID scanId = UUID.randomUUID();
        Scan scan = createScan(scanId);
        when(scanRepository.findById(scanId)).thenReturn(Optional.of(scan));
        Repository repository = createRepository();
        when(repositoryRepository.findById(scan.getRepositoryId())).thenReturn(Optional.of(repository));
        SandboxWorkspace workspace = new SandboxWorkspace(scanId.toString(), "workspace-test", tempDir,
                tempDir.resolve("repo"), "container-test");
        when(sandboxManager.createWorkspace(scanId.toString())).thenReturn(workspace);
        Files.createDirectories(workspace.getRepositoryPath());
        when(gitleaksScanner.scan(any(SandboxWorkspace.class), any(Scan.class))).thenReturn(gitleaks);
        when(osvScanner.scan(any(SandboxWorkspace.class), any(Scan.class))).thenReturn(osv);
        when(deduplicator.deduplicate(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(findingRepository.saveAll(any())).thenAnswer(invocation -> invocation.getArgument(0));
        service.processScan(scanId);
        org.mockito.ArgumentCaptor<ScannerExecution> captor = org.mockito.ArgumentCaptor.forClass(ScannerExecution.class);
        verify(scannerExecutionRepository, org.mockito.Mockito.atLeastOnce()).save(captor.capture());
        return captor.getAllValues();
    }

    private ScannerExecution latest(List<ScannerExecution> rows, String scanner) {
        return rows.stream().filter(row -> scanner.equals(row.getScannerName()))
                .reduce((first, second) -> second).orElseThrow();
    }

    private Scan createScan(
            UUID scanId) {

        Scan scan =
                new Scan();

        scan.setId(
                scanId
        );

        scan.setRepositoryId(
                UUID.randomUUID()
        );

        scan.setStatus(
                ScanStatus.QUEUED
        );

        return scan;
    }

    private Repository createRepository() {

        Repository repository =
                new Repository();

        repository.setId(
                UUID.randomUUID()
        );

        repository.setGithubUrl(
                "https://github.com/test/repo"
        );

        repository.setOwner(
                "test"
        );

        repository.setName(
                "repo"
        );

        repository.setDefaultBranch(
                "main"
        );

        return repository;
    }

    private Finding createFinding(
            UUID scanId) {

        Finding finding =
                new Finding();

        finding.setScanId(
                scanId
        );

        finding.setScanner(
                "Gitleaks"
        );

        finding.setCategory(
                FindingCategory.SECURITY
        );

        finding.setSeverity(
                Severity.HIGH
        );

        finding.setRuleId(
                "generic-api-key"
        );

        finding.setTitle(
                "Potential API key"
        );

        finding.setMessage(
                "Potential secret detected"
        );

        finding.setFilePath(
                "config.txt"
        );

        finding.setLineStart(
                1
        );

        finding.setLineEnd(
                1
        );

        finding.setFingerprint(
                UUID.randomUUID()
                        .toString()
                        .replace(
                                "-",
                                ""
                        )
        );

        return finding;
    }
}

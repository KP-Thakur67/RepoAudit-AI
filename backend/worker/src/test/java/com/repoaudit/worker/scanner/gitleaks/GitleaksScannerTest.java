package com.repoaudit.worker.scanner.gitleaks;

import com.repoaudit.shared.entity.Scan;
import com.repoaudit.shared.enums.FindingCategory;
import com.repoaudit.shared.enums.Severity;
import com.repoaudit.worker.config.ScannerProperties;
import com.repoaudit.worker.sandbox.DockerExecutionResult;
import com.repoaudit.worker.sandbox.SandboxException;
import com.repoaudit.worker.sandbox.SandboxManager;
import com.repoaudit.worker.sandbox.SandboxWorkspace;
import com.repoaudit.worker.scanner.ScannerExecutionStatus;
import com.repoaudit.worker.scanner.ScannerResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GitleaksScannerTest {

    private SandboxManager sandboxManager;
    private ScannerProperties scannerProperties;
    private GitleaksScanner gitleaksScanner;

    @BeforeEach
    void setUp() {
        sandboxManager = mock(SandboxManager.class);

        scannerProperties = new ScannerProperties();
        scannerProperties.getGitleaks().setEnabled(true);
        scannerProperties.getGitleaks()
                .setImage("zricethezav/gitleaks:v8.18.4");
        scannerProperties.getGitleaks()
                .setTimeoutSeconds(60L);

        when(sandboxManager.isAvailable())
                .thenReturn(true);

        gitleaksScanner =
                new GitleaksScanner(
                        sandboxManager,
                        scannerProperties
                );
    }

    @Test
    @DisplayName("Gitleaks scanner name")
    void testScannerName() {
        assertEquals(
                "Gitleaks",
                gitleaksScanner.getName()
        );
    }

    @Test
    @DisplayName("Successful scan with findings")
    void testSuccessfulScanWithFindings(
            @TempDir Path tempDir) throws IOException {

        Scan scan = new Scan();
        scan.setId(UUID.randomUUID());

        SandboxWorkspace workspace =
                new SandboxWorkspace(
                        scan.getId().toString(),
                        "ws-1",
                        tempDir,
                        tempDir.resolve("repo"),
                        "c-1"
                );

        String jsonReport = """
                [
                  {
                    "Description": "AWS Access Key",
                    "StartLine": 10,
                    "EndLine": 10,
                    "StartColumn": 1,
                    "EndColumn": 20,
                    "Match": "AKIAIOSFODNN7EXAMPLE",
                    "Secret": "AKIAIOSFODNN7EXAMPLE",
                    "File": "/workspace/repo/src/main/resources/application.properties",
                    "RuleID": "aws-access-key",
                    "Entropy": 3.5
                  }
                ]
                """;

        Files.writeString(
                tempDir.resolve("gitleaks-report.json"),
                jsonReport
        );

        when(
                sandboxManager.runInSandbox(
                        any(),
                        anyString(),
                        anyList(),
                        anyBoolean(),
                        anyLong()
                )
        ).thenReturn(
                new DockerExecutionResult(
                        0,
                        "",
                        ""
                )
        );

        ScannerResult result =
                gitleaksScanner.scan(
                        workspace,
                        scan
                );

        assertEquals(
                ScannerExecutionStatus.SUCCESS,
                result.status()
        );

        assertEquals(
                1,
                result.findings().size()
        );

        var finding = result.findings().get(0);

        assertEquals(
                "Gitleaks",
                finding.getScanner()
        );

        assertEquals(
                FindingCategory.SECURITY,
                finding.getCategory()
        );

        assertEquals(
                Severity.CRITICAL,
                finding.getSeverity()
        );

        assertEquals(
                "aws-access-key",
                finding.getRuleId()
        );

        assertEquals(
                "src/main/resources/application.properties",
                finding.getFilePath()
        );

        assertEquals(
                10,
                finding.getLineStart()
        );

        assertNotNull(
                finding.getFingerprint()
        );
    }

    @Test
    @DisplayName("Successful scan with zero findings")
    void testSuccessfulScanWithZeroFindings(
            @TempDir Path tempDir) throws IOException {

        Scan scan = new Scan();
        scan.setId(UUID.randomUUID());

        SandboxWorkspace workspace =
                new SandboxWorkspace(
                        scan.getId().toString(),
                        "ws-1",
                        tempDir,
                        tempDir.resolve("repo"),
                        "c-1"
                );

        Files.writeString(
                tempDir.resolve("gitleaks-report.json"),
                "[]"
        );

        when(
                sandboxManager.runInSandbox(
                        any(),
                        anyString(),
                        anyList(),
                        anyBoolean(),
                        anyLong()
                )
        ).thenReturn(
                new DockerExecutionResult(
                        0,
                        "",
                        ""
                )
        );

        ScannerResult result =
                gitleaksScanner.scan(
                        workspace,
                        scan
                );

        assertEquals(
                ScannerExecutionStatus.SUCCESS,
                result.status()
        );

        assertTrue(
                result.findings().isEmpty()
        );
    }

    @Test
    @DisplayName("Malformed JSON output handles gracefully")
    void testMalformedJsonHandling(
            @TempDir Path tempDir) throws IOException {

        Scan scan = new Scan();
        scan.setId(UUID.randomUUID());

        SandboxWorkspace workspace =
                new SandboxWorkspace(
                        scan.getId().toString(),
                        "ws-1",
                        tempDir,
                        tempDir.resolve("repo"),
                        "c-1"
                );

        Files.writeString(
                tempDir.resolve("gitleaks-report.json"),
                "{ invalid json "
        );

        when(
                sandboxManager.runInSandbox(
                        any(),
                        anyString(),
                        anyList(),
                        anyBoolean(),
                        anyLong()
                )
        ).thenReturn(
                new DockerExecutionResult(
                        0,
                        "",
                        ""
                )
        );

        ScannerResult result =
                gitleaksScanner.scan(
                        workspace,
                        scan
                );

        assertEquals(
                ScannerExecutionStatus.FAILED,
                result.status()
        );

        assertTrue(
                result.errorMessage()
                        .contains(
                                "Failed to parse Gitleaks JSON"
                        )
        );
    }

    @Test
    @DisplayName("Scanner command failure handles properly")
    void testScannerCommandFailure(
            @TempDir Path tempDir) {

        Scan scan = new Scan();
        scan.setId(UUID.randomUUID());

        SandboxWorkspace workspace =
                new SandboxWorkspace(
                        scan.getId().toString(),
                        "ws-1",
                        tempDir,
                        tempDir.resolve("repo"),
                        "c-1"
                );

        when(
                sandboxManager.runInSandbox(
                        any(),
                        anyString(),
                        anyList(),
                        anyBoolean(),
                        anyLong()
                )
        ).thenReturn(
                new DockerExecutionResult(
                        2,
                        "",
                        "Fatal error scanning repository"
                )
        );

        ScannerResult result =
                gitleaksScanner.scan(
                        workspace,
                        scan
                );

        assertEquals(
                ScannerExecutionStatus.FAILED,
                result.status()
        );

        assertTrue(
                result.errorMessage()
                        .contains(
                                "Fatal error scanning repository"
                        )
        );
    }

    @Test
    @DisplayName("Timeout handling")
    void testScannerTimeout(
            @TempDir Path tempDir) {

        Scan scan = new Scan();
        scan.setId(UUID.randomUUID());

        SandboxWorkspace workspace =
                new SandboxWorkspace(
                        scan.getId().toString(),
                        "ws-1",
                        tempDir,
                        tempDir.resolve("repo"),
                        "c-1"
                );

        when(
                sandboxManager.runInSandbox(
                        any(),
                        anyString(),
                        anyList(),
                        anyBoolean(),
                        anyLong()
                )
        ).thenThrow(
                new SandboxException(
                        "Docker command timed out after 60 seconds"
                )
        );

        ScannerResult result =
                gitleaksScanner.scan(
                        workspace,
                        scan
                );

        assertEquals(
                ScannerExecutionStatus.TIMED_OUT,
                result.status()
        );

        assertTrue(
                result.errorMessage()
                        .contains("timed out")
        );
    }

    @Test
    @DisplayName("Unavailable executable/image or Docker daemon")
    void testUnavailableScanner(
            @TempDir Path tempDir) {

        Scan scan = new Scan();
        scan.setId(UUID.randomUUID());

        SandboxWorkspace workspace =
                new SandboxWorkspace(
                        scan.getId().toString(),
                        "ws-1",
                        tempDir,
                        tempDir.resolve("repo"),
                        "c-1"
                );

        when(sandboxManager.isAvailable())
                .thenReturn(false);

        ScannerResult result =
                gitleaksScanner.scan(
                        workspace,
                        scan
                );

        assertEquals(
                ScannerExecutionStatus.UNAVAILABLE,
                result.status()
        );
    }

    @Test
    @DisplayName("Secret values are never logged or preserved in finding message")
    void testSecretValuesAreNotLogged(
            @TempDir Path tempDir) throws IOException {

        Scan scan = new Scan();
        scan.setId(UUID.randomUUID());

        SandboxWorkspace workspace =
                new SandboxWorkspace(
                        scan.getId().toString(),
                        "ws-1",
                        tempDir,
                        tempDir.resolve("repo"),
                        "c-1"
                );

        String sensitiveToken =
                "ghp_VerySecretGitHubPersonalAccessToken999";

        String jsonReport = String.format("""
                [
                  {
                    "Description": "GitHub Personal Access Token",
                    "StartLine": 12,
                    "EndLine": 12,
                    "Match": "%s",
                    "Secret": "%s",
                    "File": "/workspace/repo/src/test.txt",
                    "RuleID": "github-pat"
                  }
                ]
                """,
                sensitiveToken,
                sensitiveToken
        );

        Files.writeString(
                tempDir.resolve("gitleaks-report.json"),
                jsonReport
        );

        when(
                sandboxManager.runInSandbox(
                        any(),
                        anyString(),
                        anyList(),
                        anyBoolean(),
                        anyLong()
                )
        ).thenReturn(
                new DockerExecutionResult(
                        0,
                        "",
                        ""
                )
        );

        ScannerResult result =
                gitleaksScanner.scan(
                        workspace,
                        scan
                );

        var finding = result.findings().get(0);

        assertFalse(
                finding.getMessage()
                        .contains(sensitiveToken)
        );

        assertFalse(
                finding.getTitle()
                        .contains(sensitiveToken)
        );

        assertFalse(
                finding.getFingerprint()
                        .contains(sensitiveToken)
        );
    }
}
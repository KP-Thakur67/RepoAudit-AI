package com.repoaudit.worker.scanner.osv;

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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class OsvScannerTest {

    private SandboxManager sandboxManager;
    private ScannerProperties scannerProperties;
    private OsvScanner osvScanner;

    @BeforeEach
    void setUp() {
        sandboxManager = mock(SandboxManager.class);

        scannerProperties = new ScannerProperties();
        scannerProperties.getOsv().setEnabled(true);
        scannerProperties.getOsv()
                .setImage("ghcr.io/google/osv-scanner:v1.9.2");
        scannerProperties.getOsv()
                .setTimeoutSeconds(120L);

        when(sandboxManager.isAvailable())
                .thenReturn(true);

        osvScanner =
                new OsvScanner(
                        sandboxManager,
                        scannerProperties
                );
    }

    @Test
    @DisplayName("OSV scanner name")
    void testScannerName() {
        assertEquals(
                "OSV-Scanner",
                osvScanner.getName()
        );
    }

    @Test
    @DisplayName("Vulnerable dependency result correctly parsed")
    void testVulnerableDependencyResult(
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

        String osvJson = """
                {
                  "results": [
                    {
                      "source": {
                        "path": "/workspace/repo/pom.xml",
                        "type": "lockfile"
                      },
                      "packages": [
                        {
                          "package": {
                            "name": "org.yaml:snakeyaml",
                            "version": "1.33",
                            "ecosystem": "Maven"
                          },
                          "vulnerabilities": [
                            {
                              "id": "GHSA-mjnx-89v3-cq6w",
                              "summary": "SnakeYaml Deserialization Vulnerability",
                              "aliases": ["CVE-2022-1471"],
                              "database_specific": {
                                "severity": "CRITICAL"
                              },
                              "affected": [
                                {
                                  "ranges": [
                                    {
                                      "events": [
                                        { "introduced": "0" },
                                        { "fixed": "2.0" }
                                      ]
                                    }
                                  ]
                                }
                              ]
                            }
                          ]
                        }
                      ]
                    }
                  ]
                }
                """;

        Files.writeString(
                tempDir.resolve("osv-report.json"),
                osvJson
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
                        1,
                        "",
                        ""
                )
        );

        ScannerResult result =
                osvScanner.scan(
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
                "OSV-Scanner",
                finding.getScanner()
        );

        assertEquals(
                FindingCategory.DEPENDENCY,
                finding.getCategory()
        );

        assertEquals(
                Severity.CRITICAL,
                finding.getSeverity()
        );

        assertEquals(
                "GHSA-mjnx-89v3-cq6w",
                finding.getRuleId()
        );

        assertEquals(
                "CVE-2022-1471",
                finding.getVulnerabilityId()
        );

        assertEquals(
                "org.yaml:snakeyaml",
                finding.getDependencyName()
        );

        assertEquals(
                "1.33",
                finding.getDependencyVersion()
        );

        assertEquals(
                "2.0",
                finding.getFixedVersion()
        );

        assertEquals(
                "pom.xml",
                finding.getFilePath()
        );

        assertNotNull(
                finding.getFingerprint()
        );
    }

    @Test
    @DisplayName("Zero vulnerabilities returns empty list successfully")
    void testZeroVulnerabilities(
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
                tempDir.resolve("osv-report.json"),
                "{\"results\": []}"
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
                osvScanner.scan(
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
    @DisplayName("Unsupported repository exit code 128 handled as zero findings")
    void testUnsupportedRepositoryExitCode128(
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
                        128,
                        "No package sources found",
                        ""
                )
        );

        ScannerResult result =
                osvScanner.scan(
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
    @DisplayName("Malformed JSON handled gracefully")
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
                tempDir.resolve("osv-report.json"),
                "{ unclosed json"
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
                        1,
                        "",
                        ""
                )
        );

        ScannerResult result =
                osvScanner.scan(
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
                                "Failed to parse OSV Scanner JSON report"
                        )
        );
    }

    @Test
    @DisplayName("Command failure with non-zero exit code")
    void testCommandFailure(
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
                        "Failed to connect to OSV database"
                )
        );

        ScannerResult result =
                osvScanner.scan(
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
                                "Failed to connect to OSV database"
                        )
        );
    }

    @Test
    @DisplayName("Timeout handling")
    void testTimeoutHandling(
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
                        "Docker command timed out after 120 seconds"
                )
        );

        ScannerResult result =
                osvScanner.scan(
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
}
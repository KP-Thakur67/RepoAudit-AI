package com.repoaudit.worker.scanner.documentation;

import com.repoaudit.shared.entity.Finding;
import com.repoaudit.shared.entity.Scan;
import com.repoaudit.shared.enums.FindingCategory;
import com.repoaudit.shared.enums.Severity;
import com.repoaudit.worker.sandbox.SandboxWorkspace;
import com.repoaudit.worker.scanner.ScannerExecutionStatus;
import com.repoaudit.worker.scanner.ScannerResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DocumentationScannerTest {

    @TempDir
    Path tempDir;

    @Test
    void detectsDocumentationIssues() throws Exception {

        Files.writeString(
                tempDir.resolve("README.md"),
                """
                # RepoAudit AI
                TODO: finish this documentation.
                This is teh project.
                [Missing](missing.md)
                [Outside](../outside.md)
                # Installation
                """,
                StandardCharsets.UTF_8
        );

        Files.createDirectories(
                tempDir.resolve("docs")
        );

        Files.writeString(
                tempDir.resolve("docs/guide.md"),
                """
                # Guide

                ## Empty section

                ## Notes
                lorem ipsum
                """,
                StandardCharsets.UTF_8
        );

        Files.writeString(
                tempDir.resolve("CONTRIBUTING.md"),
                "",
                StandardCharsets.UTF_8
        );

        Scan scan = scan();

        ScannerResult result =
                new DocumentationScanner().scan(
                        workspace(),
                        scan
                );

        assertEquals(
                ScannerExecutionStatus.SUCCESS,
                result.status()
        );

        Set<String> rules =
                result.findings()
                        .stream()
                        .map(Finding::getRuleId)
                        .collect(Collectors.toSet());

        assertTrue(rules.contains("DOC-BROKEN-LINK"));
        assertTrue(rules.contains("DOC-EMPTY-SECTION"));
        assertTrue(rules.contains("DOC-TODO"));
        assertTrue(rules.contains("DOC-PLACEHOLDER"));
        assertTrue(rules.contains("DOC-MARKDOWN"));
        assertTrue(rules.contains("DOC-MISSING-SECTION"));
        assertTrue(rules.contains("DOC-EMPTY-FILE"));

        assertTrue(
                result.findings()
                        .stream()
                        .allMatch(finding ->
                                finding.getCategory()
                                        == FindingCategory.DOCUMENTATION)
        );
    }

    @Test
    void detectsShortReadme() throws Exception {

        Files.writeString(
                tempDir.resolve("README.md"),
                "Short",
                StandardCharsets.UTF_8
        );

        ScannerResult result =
                new DocumentationScanner().scan(
                        workspace(),
                        scan()
                );

        Finding finding =
                result.findings()
                        .stream()
                        .filter(f ->
                                "DOC-SHORT-README"
                                        .equals(f.getRuleId()))
                        .findFirst()
                        .orElseThrow();

        assertEquals(
                Severity.LOW,
                finding.getSeverity()
        );

        assertEquals(
                FindingCategory.DOCUMENTATION,
                finding.getCategory()
        );
        assertEquals("README.md", finding.getFilePath());
        assertEquals(1, finding.getLineStart());
        assertEquals(1, finding.getLineEnd());
        assertEquals("README is too short", finding.getTitle());
        assertTrue(finding.getMessage().contains("very little meaningful content"));
        assertEquals("Documentation", finding.getScanner());
        assertEquals("DOC-SHORT-README", finding.getRuleId());
        assertTrue(finding.getFingerprint() != null
                && !finding.getFingerprint().isBlank());
    }

    @Test
    void ignoresExternalLinksAndCodeBlocks() throws Exception {

        Files.writeString(
                tempDir.resolve("README.md"),
                """
                # Project

                [Website](https://example.com)
                [Email](mailto:test@example.com)

                ```text
                [Missing](missing.md)
                TODO: example
                ```

                [Valid](docs/guide.md)
                """,
                StandardCharsets.UTF_8
        );

        Files.createDirectories(
                tempDir.resolve("docs")
        );

        Files.writeString(
                tempDir.resolve("docs/guide.md"),
                "# Guide\nContent",
                StandardCharsets.UTF_8
        );

        ScannerResult result =
                new DocumentationScanner().scan(
                        workspace(),
                        scan()
                );

        assertFalse(
                result.findings()
                        .stream()
                        .anyMatch(f ->
                                "DOC-BROKEN-LINK"
                                        .equals(f.getRuleId()))
        );

        assertFalse(
                result.findings()
                        .stream()
                        .anyMatch(f ->
                                "DOC-TODO"
                                        .equals(f.getRuleId()))
        );
    }

    @Test
    void returnsSuccessWhenNoDocumentationExists() {

        ScannerResult result =
                new DocumentationScanner().scan(
                        workspace(),
                        scan()
                );

        assertEquals(
                ScannerExecutionStatus.SUCCESS,
                result.status()
        );

        assertTrue(result.findings().isEmpty());
    }

    @Test
    void rejectsMissingLocalLinkOutsideRepository() throws Exception {

        Files.writeString(
                tempDir.resolve("README.md"),
                """
                # Project
                [Outside](../../outside.md)
                """,
                StandardCharsets.UTF_8
        );

        ScannerResult result =
                new DocumentationScanner().scan(
                        workspace(),
                        scan()
                );

        Finding finding =
                result.findings()
                        .stream()
                        .filter(f ->
                                "DOC-BROKEN-LINK"
                                        .equals(f.getRuleId()))
                        .findFirst()
                        .orElseThrow();

        assertEquals(
                Severity.MEDIUM,
                finding.getSeverity()
        );
    }

    private SandboxWorkspace workspace() {
        return new SandboxWorkspace(
                "scan",
                "workspace",
                tempDir,
                tempDir,
                "container"
        );
    }

    private Scan scan() {
        Scan scan = new Scan();
        scan.setId(UUID.randomUUID());
        return scan;
    }
}

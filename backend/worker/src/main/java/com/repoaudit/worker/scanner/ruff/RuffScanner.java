
        package com.repoaudit.worker.scanner.ruff;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.repoaudit.shared.entity.Finding;
import com.repoaudit.shared.entity.Scan;
import com.repoaudit.shared.enums.FindingCategory;
import com.repoaudit.shared.enums.Severity;
import com.repoaudit.shared.util.FindingFingerprintGenerator;
import com.repoaudit.worker.config.ScannerProperties;
import com.repoaudit.worker.language.ProjectLanguage;
import com.repoaudit.worker.language.ProjectLanguageDetector;
import com.repoaudit.worker.sandbox.DockerExecutionResult;
import com.repoaudit.worker.sandbox.SandboxException;
import com.repoaudit.worker.sandbox.SandboxManager;
import com.repoaudit.worker.sandbox.SandboxWorkspace;
import com.repoaudit.worker.scanner.Scanner;
import com.repoaudit.worker.scanner.ScannerResult;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Component
public class RuffScanner implements Scanner {

    private static final String NAME = "Ruff";

    private final SandboxManager sandboxManager;
    private final ScannerProperties properties;
    private final ProjectLanguageDetector languageDetector;

    private final ObjectMapper mapper =
            new ObjectMapper();

    public RuffScanner(
            SandboxManager sandboxManager,
            ScannerProperties properties,
            ProjectLanguageDetector languageDetector) {

        this.sandboxManager = sandboxManager;
        this.properties = properties;
        this.languageDetector = languageDetector;
    }

    @Override
    public String getName() {
        return NAME;
    }

    @Override
    public ScannerResult scan(
            SandboxWorkspace workspace,
            Scan scan) {

        long start =
                System.currentTimeMillis();

        if (!languageDetector.has(
                workspace.getRepositoryPath(),
                ProjectLanguage.PYTHON
        )) {

            return ScannerResult.unavailable(
                    NAME,
                    "Project does not contain Python"
            );
        }

        if (!properties.getRuff().isEnabled()) {

            return ScannerResult.unavailable(
                    NAME,
                    "Scanner disabled in configuration"
            );
        }

        if (!sandboxManager.isAvailable()) {

            return ScannerResult.unavailable(
                    NAME,
                    "Docker sandbox is unavailable"
            );
        }

        try {

            DockerExecutionResult result =
                    sandboxManager.runInSandbox(
                            workspace,
                            properties.getRuff().getImage(),
                            List.of(
                                    "check",
                                    "--output-format",
                                    "json",
                                    "/workspace/repo"
                            ),
                            false,
                            properties
                                    .getRuff()
                                    .getTimeoutSeconds()
                    );

            long duration =
                    System.currentTimeMillis()
                            - start;

            /*
             * Ruff returns 1 when violations exist.
             */
            if (result.exitCode() != 0
                    && result.exitCode() != 1) {

                return ScannerResult.failure(
                        NAME,
                        diagnostic(result),
                        duration
                );
            }

            String json =
                    result.stdout() == null
                            ? ""
                            : result.stdout().trim();

            if (json.isBlank()) {

                return ScannerResult.success(
                        NAME,
                        List.of(),
                        duration
                );
            }

            JsonNode root =
                    mapper.readTree(json);

            if (!root.isArray()) {

                return ScannerResult.failure(
                        NAME,
                        "Ruff output is not a JSON array",
                        duration
                );
            }

            List<Finding> findings =
                    new ArrayList<>();

            for (JsonNode node : root) {

                String code =
                        text(
                                node,
                                "code",
                                "ruff"
                        );

                String message =
                        text(
                                node,
                                "message",
                                "Ruff issue"
                        );

                String path =
                        sanitize(
                                text(
                                        node,
                                        "filename",
                                        ""
                                )
                        );

                JsonNode location =
                        node.get("location");

                int row =
                        location == null
                                ? 0
                                : location
                                  .path("row")
                                  .asInt(0);

                int endRow =
                        location == null
                                ? row
                                : location
                                  .path("end_row")
                                  .asInt(row);

                Severity severity =
                        severity(code);

                Finding finding =
                        new Finding();

                finding.setScanId(
                        scan.getId()
                );

                finding.setScanner(
                        NAME
                );

                finding.setCategory(
                        FindingCategory.STATIC_ANALYSIS
                );

                finding.setSeverity(
                        severity
                );

                finding.setRuleId(
                        code
                );

                finding.setTitle(
                        code + ": " + message
                );

                finding.setMessage(
                        message
                );

                finding.setFilePath(
                        path
                );

                finding.setLineStart(
                        row == 0
                                ? null
                                : row
                );

                finding.setLineEnd(
                        endRow == 0
                                ? null
                                : endRow
                );

                finding.setFingerprint(
                        FindingFingerprintGenerator.generate(
                                NAME,
                                code,
                                path,
                                row,
                                null,
                                message
                        )
                );

                finding.setCreatedAt(
                        LocalDateTime.now()
                );

                findings.add(
                        finding
                );
            }

            return ScannerResult.success(
                    NAME,
                    findings,
                    duration
            );

        } catch (SandboxException e) {

            long duration =
                    System.currentTimeMillis()
                            - start;

            if (e.getMessage() != null
                    && e.getMessage()
                    .toLowerCase()
                    .contains("timed out")) {

                return ScannerResult.timeout(
                        NAME,
                        e.getMessage(),
                        duration
                );
            }

            return ScannerResult.failure(
                    NAME,
                    e.getMessage(),
                    duration
            );

        } catch (Exception e) {

            return ScannerResult.failure(
                    NAME,
                    "Failed to parse Ruff JSON: "
                            + e.getMessage(),
                    System.currentTimeMillis()
                            - start
            );
        }
    }

    private Severity severity(
            String code) {

        if (code == null) {
            return Severity.MEDIUM;
        }

        String normalized =
                code.toUpperCase();

        if (normalized.startsWith("S")
                || normalized.startsWith("B")
                || normalized.startsWith("BLE")) {

            return Severity.HIGH;
        }

        if (normalized.startsWith("E")
                || normalized.startsWith("F")) {

            return Severity.MEDIUM;
        }

        if (normalized.startsWith("I")
                || normalized.startsWith("UP")) {

            return Severity.LOW;
        }

        return Severity.MEDIUM;
    }

    private String text(
            JsonNode node,
            String field,
            String fallback) {

        String value =
                node.path(field)
                        .asText();

        return value == null
                || value.isBlank()
                ? fallback
                : value;
    }

    private String sanitize(
            String path) {

        if (path == null) {
            return "";
        }

        return path
                .replace('\\', '/')
                .replace(
                        "/workspace/repo/",
                        ""
                )
                .replace(
                        "/workspace/",
                        ""
                );
    }

    private String diagnostic(
            DockerExecutionResult result) {

        String stderr =
                result.stderr() == null
                        ? ""
                        : result.stderr();

        String stdout =
                result.stdout() == null
                        ? ""
                        : result.stdout();

        return "Ruff failed (exit code "
                + result.exitCode()
                + "): "
                + (stderr.isBlank()
                ? stdout
                : stderr);
    }
}


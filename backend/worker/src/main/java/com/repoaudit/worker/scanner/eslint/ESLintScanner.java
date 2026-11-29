
        package com.repoaudit.worker.scanner.eslint;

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

import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

@Component
public class ESLintScanner implements Scanner {

    private static final String NAME = "ESLint";

    private final SandboxManager sandboxManager;
    private final ScannerProperties properties;
    private final ProjectLanguageDetector languageDetector;

    private final ObjectMapper mapper =
            new ObjectMapper();

    public ESLintScanner(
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

        Path repository =
                workspace.getRepositoryPath();

        Set<ProjectLanguage> languages =
                languageDetector.detect(
                        repository
                );

        if (!languages.contains(
                ProjectLanguage.JAVASCRIPT
        ) && !languages.contains(
                ProjectLanguage.TYPESCRIPT
        )) {

            return ScannerResult.unavailable(
                    NAME,
                    "Project does not contain JavaScript or TypeScript"
            );
        }

        if (!properties.getEslint().isEnabled()) {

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

        /*
         * ESLint runs without trusting repository-provided
         * executable scripts.
         *
         * --no-config-lookup prevents arbitrary local
         * eslint configuration from changing execution.
         */
        List<String> commandArgs = List.of(
                "npx",
                "--yes",
                "-p",
                "eslint@10.4.0",
                "-p",
                "@typescript-eslint/parser@8.40.0",
                "eslint",
                "--no-config-lookup",
                "--format",
                "json",
                "/workspace/repo"
        );

        try {

            DockerExecutionResult result =
                    sandboxManager.runInSandbox(
                            workspace,
                            properties
                                    .getEslint()
                                    .getImage(),
                            commandArgs,
                            true,
                            properties
                                    .getEslint()
                                    .getTimeoutSeconds()
                    );

            long duration =
                    System.currentTimeMillis()
                            - start;

            /*
             * ESLint uses exit code 1 when lint
             * violations are found.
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
                        "ESLint output is not a JSON array",
                        duration
                );
            }

            List<Finding> findings =
                    new ArrayList<>();

            for (JsonNode file : root) {

                String path =
                        sanitize(
                                file.path(
                                        "filePath"
                                ).asText()
                        );

                JsonNode messages =
                        file.get("messages");

                if (messages == null
                        || !messages.isArray()) {

                    continue;
                }

                for (JsonNode message :
                        messages) {

                    String rule =
                            text(
                                    message,
                                    "ruleId",
                                    "eslint-error"
                            );

                    String title =
                            text(
                                    message,
                                    "message",
                                    "ESLint issue"
                            );

                    int line =
                            intValue(
                                    message,
                                    "line",
                                    0
                            );

                    int endLine =
                            intValue(
                                    message,
                                    "endLine",
                                    line
                            );

                    int nativeSeverity =
                            message.path(
                                    "severity"
                            ).asInt(1);

                    Severity severity =
                            nativeSeverity >= 2
                                    ? Severity.HIGH
                                    : Severity.MEDIUM;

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
                            rule
                    );

                    finding.setTitle(
                            title
                    );

                    finding.setMessage(
                            title
                    );

                    finding.setFilePath(
                            path
                    );

                    finding.setLineStart(
                            line == 0
                                    ? null
                                    : line
                    );

                    finding.setLineEnd(
                            endLine == 0
                                    ? null
                                    : endLine
                    );

                    finding.setFingerprint(
                            FindingFingerprintGenerator.generate(
                                    NAME,
                                    rule,
                                    path,
                                    line,
                                    null,
                                    title
                            )
                    );

                    finding.setCreatedAt(
                            LocalDateTime.now()
                    );

                    findings.add(
                            finding
                    );
                }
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
                    "Failed to parse ESLint JSON: "
                            + e.getMessage(),
                    System.currentTimeMillis()
                            - start
            );
        }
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

        String output =
                stderr.isBlank()
                        ? stdout
                        : stderr;

        return "ESLint failed (exit code "
                + result.exitCode()
                + "): "
                + output;
    }

    private String text(
            JsonNode node,
            String field,
            String fallback) {

        String value =
                node.path(field)
                        .asText();

        if (value == null
                || value.isBlank()
                || "null".equals(value)) {

            return fallback;
        }

        return value;
    }

    private int intValue(
            JsonNode node,
            String field,
            int fallback) {

        JsonNode value =
                node.path(field);

        return value.canConvertToInt()
                ? value.asInt()
                : fallback;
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
}


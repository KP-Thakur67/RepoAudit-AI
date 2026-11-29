package com.repoaudit.worker.scanner.semgrep;

import com.fasterxml.jackson.databind.DeserializationFeature;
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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Component
public class SemgrepScanner implements Scanner {

    private static final Logger log =
            LoggerFactory.getLogger(SemgrepScanner.class);

    private static final String SCANNER_NAME = "Semgrep";

    private final SandboxManager sandboxManager;
    private final ScannerProperties scannerProperties;
    private final ProjectLanguageDetector languageDetector;
    private final ObjectMapper objectMapper;

    public SemgrepScanner(
            SandboxManager sandboxManager,
            ScannerProperties scannerProperties,
            ProjectLanguageDetector languageDetector) {

        this.sandboxManager = sandboxManager;
        this.scannerProperties = scannerProperties;
        this.languageDetector = languageDetector;

        this.objectMapper = new ObjectMapper()
                .configure(
                        DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES,
                        false
                );
    }

    @Override
    public String getName() {
        return SCANNER_NAME;
    }

    @Override
    public ScannerResult scan(
            SandboxWorkspace workspace,
            Scan scan) {

        long startTime = System.currentTimeMillis();

        if (!scannerProperties
                .getSemgrep()
                .isEnabled()) {

            return ScannerResult.unavailable(
                    SCANNER_NAME,
                    "Scanner disabled in configuration"
            );
        }

        if (!sandboxManager.isAvailable()) {

            return ScannerResult.unavailable(
                    SCANNER_NAME,
                    "Docker sandbox is unavailable"
            );
        }

        Path repositoryPath =
                workspace.getRepositoryPath();

        Set<ProjectLanguage> languages =
                languageDetector.detect(repositoryPath);

        if (languages.isEmpty()
                && !containsYamlFiles(repositoryPath)) {

            return ScannerResult.unavailable(
                    SCANNER_NAME,
                    "No supported programming language or YAML configuration detected"
            );
        }

        List<String> configs =
                buildConfigs(
                        repositoryPath,
                        languages
                );

        if (configs.isEmpty()) {

            return ScannerResult.unavailable(
                    SCANNER_NAME,
                    "No Semgrep configuration available for detected project"
            );
        }

        /*
         * IMPORTANT:
         *
         * Do NOT use:
         *
         * --config auto
         *
         * Auto configuration can select unrelated framework rules.
         *
         * Example:
         * Java/Spring repository
         * -> should not execute Django/Python rules.
         */
        List<String> commandArgs =
                new ArrayList<>();

        commandArgs.add("semgrep");
        commandArgs.add("scan");
        commandArgs.add("--json");

        for (String config : configs) {

            commandArgs.add("--config");
            commandArgs.add(config);
        }

        commandArgs.add("/workspace/repo");

        log.info(
                "Starting Semgrep scanner for scanId={} languages={} configs={}",
                scan.getId(),
                languages,
                configs
        );

        try {

            DockerExecutionResult executionResult =
                    sandboxManager.runInSandbox(
                            workspace,
                            scannerProperties
                                    .getSemgrep()
                                    .getImage(),
                            commandArgs,
                            true,
                            scannerProperties
                                    .getSemgrep()
                                    .getTimeoutSeconds()
                    );

            long durationMs =
                    System.currentTimeMillis()
                            - startTime;

            int exitCode =
                    executionResult.exitCode();

            /*
             * Semgrep:
             *
             * 0 = successful scan with no findings
             * 1 = successful scan with findings
             *
             * Other exit codes indicate execution/configuration
             * problems.
             */
            if (exitCode != 0
                    && exitCode != 1) {

                String diagnostic =
                        buildDiagnosticMessage(
                                executionResult
                        );

                return ScannerResult.failure(
                        SCANNER_NAME,
                        "Semgrep failed (exit code "
                                + exitCode
                                + "): "
                                + diagnostic,
                        durationMs
                );
            }

            String json =
                    executionResult.stdout() == null
                            ? ""
                            : executionResult.stdout().trim();

            if (json.isBlank()) {

                return ScannerResult.failure(
                        SCANNER_NAME,
                        "Semgrep returned no JSON output",
                        durationMs
                );
            }

            JsonNode root;

            try {

                root =
                        objectMapper.readTree(json);

            } catch (Exception e) {

                return ScannerResult.failure(
                        SCANNER_NAME,
                        "Failed to parse Semgrep JSON report: "
                                + e.getMessage(),
                        durationMs
                );
            }

            JsonNode results =
                    root.get("results");

            if (results == null
                    || !results.isArray()) {

                return ScannerResult.failure(
                        SCANNER_NAME,
                        "Semgrep JSON report does not contain a results array",
                        durationMs
                );
            }

            List<Finding> findings =
                    new ArrayList<>();

            for (JsonNode result : results) {

                Finding finding =
                        mapFinding(
                                result,
                                scan
                        );

                if (finding != null) {
                    findings.add(finding);
                }
            }

            log.info(
                    "Semgrep completed for scanId={} findings={}",
                    scan.getId(),
                    findings.size()
            );

            return ScannerResult.success(
                    SCANNER_NAME,
                    findings,
                    durationMs
            );

        } catch (SandboxException e) {

            long durationMs =
                    System.currentTimeMillis()
                            - startTime;

            String message =
                    e.getMessage() == null
                            ? "Sandbox execution failed"
                            : e.getMessage();

            if (message
                    .toLowerCase(Locale.ROOT)
                    .contains("timed out")) {

                return ScannerResult.timeout(
                        SCANNER_NAME,
                        message,
                        durationMs
                );
            }

            return ScannerResult.failure(
                    SCANNER_NAME,
                    message,
                    durationMs
            );

        } catch (Exception e) {

            long durationMs =
                    System.currentTimeMillis()
                            - startTime;

            log.error(
                    "Unexpected Semgrep error for scanId={}: {}",
                    scan.getId(),
                    e.getMessage(),
                    e
            );

            return ScannerResult.failure(
                    SCANNER_NAME,
                    "Unexpected error: "
                            + e.getMessage(),
                    durationMs
            );
        }
    }

    private List<String> buildConfigs(
            Path repositoryPath,
            Set<ProjectLanguage> languages) {

        List<String> configs =
                new ArrayList<>();

        /*
         * Java / Spring
         */
        if (languages.contains(ProjectLanguage.JAVA)) {
            configs.add("p/java");
        }

        /*
         * JavaScript
         */
        if (languages.contains(ProjectLanguage.JAVASCRIPT)) {
            configs.add("p/javascript");
        }

        /*
         * TypeScript
         */
        if (languages.contains(ProjectLanguage.TYPESCRIPT)) {
            configs.add("p/typescript");
        }

        /*
         * Python
         *
         * Django/Python rules are only enabled when Python is
         * actually detected in the repository.
         */
        if (languages.contains(ProjectLanguage.PYTHON)) {
            configs.add("p/python");
        }

        /*
         * Kubernetes YAML
         *
         * Enable Kubernetes rules only when YAML files exist.
         */
        if (containsYamlFiles(repositoryPath)) {
            configs.add("p/kubernetes");
        }

        /*
         * GitHub Actions
         *
         * Keep supply-chain checks for GitHub workflow files.
         */
        if (containsGitHubActions(repositoryPath)) {
            configs.add("p/github-actions");
        }

        return List.copyOf(configs);
    }

    private boolean containsYamlFiles(
            Path repositoryPath) {

        if (repositoryPath == null
                || !Files.isDirectory(repositoryPath)) {

            return false;
        }

        try {

            try (var stream =
                         Files.walk(
                                 repositoryPath,
                                 20
                         )) {

                return stream
                        .filter(Files::isRegularFile)
                        .anyMatch(path -> {

                            String name =
                                    path.getFileName()
                                            .toString()
                                            .toLowerCase(
                                                    Locale.ROOT
                                            );

                            return name.endsWith(".yml")
                                    || name.endsWith(".yaml");
                        });
            }

        } catch (IOException ignored) {

            return false;
        }
    }

    private boolean containsGitHubActions(
            Path repositoryPath) {

        if (repositoryPath == null
                || !Files.isDirectory(repositoryPath)) {

            return false;
        }

        Path workflows =
                repositoryPath
                        .resolve(".github")
                        .resolve("workflows");

        if (!Files.isDirectory(workflows)) {
            return false;
        }

        try {

            try (var stream =
                         Files.walk(
                                 workflows,
                                 5
                         )) {

                return stream
                        .filter(Files::isRegularFile)
                        .anyMatch(path -> {

                            String name =
                                    path.getFileName()
                                            .toString()
                                            .toLowerCase(
                                                    Locale.ROOT
                                            );

                            return name.endsWith(".yml")
                                    || name.endsWith(".yaml");
                        });
            }

        } catch (IOException ignored) {

            return false;
        }
    }

    private Finding mapFinding(
            JsonNode result,
            Scan scan) {

        String ruleId =
                text(
                        result,
                        "check_id"
                );

        String filePath =
                sanitizeFilePath(
                        text(
                                result,
                                "path"
                        )
                );

        JsonNode start =
                result.get("start");

        JsonNode end =
                result.get("end");

        Integer lineStart =
                integer(
                        start,
                        "line"
                );

        Integer lineEnd =
                integer(
                        end,
                        "line"
                );

        JsonNode extra =
                result.get("extra");

        String message =
                text(
                        extra,
                        "message"
                );

        String metadataSeverity =
                text(
                        extra,
                        "severity"
                );

        if (ruleId.isBlank()
                || filePath.isBlank()) {

            log.warn(
                    "Skipping malformed Semgrep finding for scanId={}: missing rule or path",
                    scan.getId()
            );

            return null;
        }

        String title =
                message.isBlank()
                        ? "Semgrep security finding: " + ruleId
                        : message;

        Severity severity =
                mapSeverity(
                        metadataSeverity
                );

        String fingerprint =
                FindingFingerprintGenerator.generate(
                        SCANNER_NAME,
                        ruleId,
                        filePath,
                        lineStart,
                        null,
                        title
                );

        Finding finding =
                new Finding();

        finding.setScanId(
                scan.getId()
        );

        finding.setScanner(
                SCANNER_NAME
        );

        finding.setCategory(
                FindingCategory.SECURITY
        );

        finding.setSeverity(
                severity
        );

        finding.setRuleId(
                ruleId
        );

        finding.setTitle(
                title
        );

        finding.setMessage(
                message.isBlank()
                        ? title
                        : message
        );

        finding.setFilePath(
                filePath
        );

        finding.setLineStart(
                lineStart
        );

        finding.setLineEnd(
                lineEnd
        );

        finding.setFingerprint(
                fingerprint
        );

        return finding;
    }

    private Severity mapSeverity(
            String value) {

        return switch (
                value == null
                        ? ""
                        : value
                          .trim()
                          .toUpperCase(Locale.ROOT)
                ) {

            case "ERROR", "CRITICAL" ->
                    Severity.CRITICAL;

            case "WARNING", "HIGH" ->
                    Severity.HIGH;

            case "INFO", "MEDIUM" ->
                    Severity.MEDIUM;

            case "LOW" ->
                    Severity.LOW;

            default ->
                    Severity.MEDIUM;
        };
    }

    private String sanitizeFilePath(
            String path) {

        if (path == null) {
            return "";
        }

        String normalized =
                path.replace('\\', '/');

        if (normalized.startsWith(
                "/workspace/repo/"
        )) {

            return normalized.substring(
                    "/workspace/repo/".length()
            );
        }

        if (normalized.startsWith(
                "/workspace/"
        )) {

            return normalized.substring(
                    "/workspace/".length()
            );
        }

        return normalized;
    }

    private String text(
            JsonNode node,
            String field) {

        if (node == null
                || !node.has(field)
                || node.get(field).isNull()) {

            return "";
        }

        return node.get(field)
                .asText("");
    }

    private Integer integer(
            JsonNode node,
            String field) {

        if (node == null
                || !node.has(field)
                || !node.get(field).canConvertToInt()) {

            return null;
        }

        return node.get(field)
                .asInt();
    }

    private String buildDiagnosticMessage(
            DockerExecutionResult result) {

        String stderr =
                result.stderr() == null
                        ? ""
                        : result.stderr().trim();

        String stdout =
                result.stdout() == null
                        ? ""
                        : result.stdout().trim();

        if (!stderr.isBlank()) {
            return stderr;
        }

        return stdout.isBlank()
                ? "No diagnostic output"
                : stdout;
    }
}
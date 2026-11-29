package com.repoaudit.worker.scanner.gitleaks;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.repoaudit.shared.entity.Finding;
import com.repoaudit.shared.entity.Scan;
import com.repoaudit.shared.enums.FindingCategory;
import com.repoaudit.shared.enums.Severity;
import com.repoaudit.shared.util.FindingFingerprintGenerator;
import com.repoaudit.worker.config.ScannerProperties;
import com.repoaudit.worker.sandbox.DockerExecutionResult;
import com.repoaudit.worker.sandbox.SandboxException;
import com.repoaudit.worker.sandbox.SandboxManager;
import com.repoaudit.worker.sandbox.SandboxWorkspace;
import com.repoaudit.worker.scanner.Scanner;
import com.repoaudit.worker.scanner.ScannerResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Component
public class GitleaksScanner implements Scanner {

    private static final Logger log = LoggerFactory.getLogger(GitleaksScanner.class);
    private static final String SCANNER_NAME = "Gitleaks";

    private final SandboxManager sandboxManager;
    private final ScannerProperties scannerProperties;
    private final ObjectMapper objectMapper;

    public GitleaksScanner(SandboxManager sandboxManager, ScannerProperties scannerProperties) {
        this.sandboxManager = sandboxManager;
        this.scannerProperties = scannerProperties;
        this.objectMapper = new ObjectMapper()
                .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    }

    @Override
    public String getName() {
        return SCANNER_NAME;
    }

    @Override
    public ScannerResult scan(SandboxWorkspace workspace, Scan scan) {
        long startTime = System.currentTimeMillis();

        if (!scannerProperties.getGitleaks().isEnabled()) {
            log.info("Gitleaks scanner is disabled in configuration.");
            return ScannerResult.unavailable(SCANNER_NAME, "Scanner disabled in configuration");
        }

        if (!sandboxManager.isAvailable()) {
            log.warn("Docker sandbox is unavailable for Gitleaks scanner.");
            return ScannerResult.unavailable(SCANNER_NAME, "Docker sandbox is unavailable");
        }

        String reportFileName = "gitleaks-report.json";
        Path hostReportPath = workspace.getHostPath().resolve(reportFileName);
        String containerReportPath = "/workspace/" + reportFileName;

        List<String> commandArgs = List.of(
                "detect",
                "--source", "/workspace/repo",
                "--report-path", containerReportPath,
                "--report-format", "json",
                "--no-git",
                "--exit-code", "0",
                "--redact"
        );

        log.info("Starting Gitleaks scanner for scanId={}", scan.getId());

        try {
            DockerExecutionResult executionResult = sandboxManager.runInSandbox(
                    workspace,
                    scannerProperties.getGitleaks().getImage(),
                    commandArgs,
                    false,
                    scannerProperties.getGitleaks().getTimeoutSeconds()
            );

            long durationMs = System.currentTimeMillis() - startTime;

            if (executionResult.exitCode() != 0 && executionResult.exitCode() != 1) {
                String errorMsg = executionResult.stderr().isBlank() ? executionResult.stdout() : executionResult.stderr();
                log.error("Gitleaks scanner execution failed with exit code {}: {}", executionResult.exitCode(), errorMsg);
                return ScannerResult.failure(SCANNER_NAME, "Gitleaks execution failed (exit code " + executionResult.exitCode() + "): " + errorMsg, durationMs);
            }

            String jsonContent = "";
            if (Files.exists(hostReportPath)) {
                jsonContent = Files.readString(hostReportPath).trim();
            } else if (!executionResult.stdout().isBlank() && executionResult.stdout().trim().startsWith("[")) {
                jsonContent = executionResult.stdout().trim();
            }

            if (jsonContent.isBlank() || jsonContent.equals("[]") || jsonContent.equals("null")) {
                log.info("Gitleaks completed for scanId={} findings=0", scan.getId());
                return ScannerResult.success(SCANNER_NAME, List.of(), durationMs);
            }

            List<GitleaksFindingDto> rawFindings;
            try {
                rawFindings = objectMapper.readValue(jsonContent, new TypeReference<List<GitleaksFindingDto>>() {});
            } catch (Exception e) {
                log.error("Failed to parse Gitleaks JSON output for scanId={}: {}", scan.getId(), e.getMessage());
                return ScannerResult.failure(SCANNER_NAME, "Failed to parse Gitleaks JSON report: " + e.getMessage(), durationMs);
            }

            List<Finding> findings = new ArrayList<>();
            for (GitleaksFindingDto raw : rawFindings) {
                Finding finding = mapToFinding(raw, scan);
                findings.add(finding);
                log.info("Gitleaks detected secret ruleId={} in file={} line={}", finding.getRuleId(), finding.getFilePath(), finding.getLineStart());
            }

            log.info("Gitleaks completed for scanId={} findings={}", scan.getId(), findings.size());
            return ScannerResult.success(SCANNER_NAME, findings, durationMs);

        } catch (SandboxException e) {
            long durationMs = System.currentTimeMillis() - startTime;
            if (e.getMessage() != null && e.getMessage().contains("timed out")) {
                log.error("Scanner timeout: Gitleaks for scanId={}", scan.getId());
                return ScannerResult.timeout(SCANNER_NAME, e.getMessage(), durationMs);
            }
            log.error("Gitleaks scanner execution failed for scanId={}: {}", scan.getId(), e.getMessage());
            return ScannerResult.failure(SCANNER_NAME, e.getMessage(), durationMs);
        } catch (Exception e) {
            long durationMs = System.currentTimeMillis() - startTime;
            log.error("Unexpected error during Gitleaks scanning for scanId={}: {}", scan.getId(), e.getMessage(), e);
            return ScannerResult.failure(SCANNER_NAME, "Unexpected error: " + e.getMessage(), durationMs);
        } finally {
            try {
                Files.deleteIfExists(hostReportPath);
            } catch (Exception ignored) {}
        }
    }

    private Finding mapToFinding(GitleaksFindingDto raw, Scan scan) {
        String cleanFilePath = sanitizeFilePath(raw.getFile());
        String ruleId = raw.getRuleID() != null ? raw.getRuleID() : "secret-detected";
        String title = raw.getDescription() != null && !raw.getDescription().isBlank()
                ? raw.getDescription()
                : "Hardcoded Secret Detected (" + ruleId + ")";
        String message = "Potential hardcoded secret matching rule '" + ruleId + "' found in " + cleanFilePath + " at line " + raw.getStartLine();

        Severity severity = determineSeverity(ruleId);

        String fingerprint = FindingFingerprintGenerator.generate(
                SCANNER_NAME,
                ruleId,
                cleanFilePath,
                raw.getStartLine(),
                null,
                title
        );

        Finding finding = new Finding();
        finding.setScanId(scan.getId());
        finding.setScanner(SCANNER_NAME);
        finding.setCategory(FindingCategory.SECURITY);
        finding.setSeverity(severity);
        finding.setRuleId(ruleId);
        finding.setTitle(title);
        finding.setMessage(message);
        finding.setFilePath(cleanFilePath);
        finding.setLineStart(raw.getStartLine());
        finding.setLineEnd(raw.getEndLine());
        finding.setFingerprint(fingerprint);
        finding.setCreatedAt(LocalDateTime.now());
        return finding;
    }

    private String sanitizeFilePath(String rawPath) {
        if (rawPath == null) return "";
        String normalized = rawPath.replace('\\', '/');
        if (normalized.startsWith("/workspace/repo/")) {
            return normalized.substring("/workspace/repo/".length());
        }
        if (normalized.startsWith("/workspace/")) {
            return normalized.substring("/workspace/".length());
        }
        return normalized;
    }

    private Severity determineSeverity(String ruleId) {
        if (ruleId == null) return Severity.HIGH;
        String lower = ruleId.toLowerCase();
        if (lower.contains("private-key") || lower.contains("aws") || lower.contains("gcp") || lower.contains("azure") || lower.contains("token")) {
            return Severity.CRITICAL;
        }
        return Severity.HIGH;
    }
}
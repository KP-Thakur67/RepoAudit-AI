package com.repoaudit.worker.scanner.osv;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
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
public class OsvScanner implements Scanner {

    private static final Logger log =
            LoggerFactory.getLogger(OsvScanner.class);

    private static final String SCANNER_NAME =
            "OSV-Scanner";

    private static final String REPORT_FILE_NAME =
            "osv-report.json";

    private final SandboxManager sandboxManager;
    private final ScannerProperties scannerProperties;
    private final ObjectMapper objectMapper;

    public OsvScanner(
            SandboxManager sandboxManager,
            ScannerProperties scannerProperties) {

        this.sandboxManager = sandboxManager;
        this.scannerProperties = scannerProperties;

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

        long startTime =
                System.currentTimeMillis();

        if (!scannerProperties.getOsv().isEnabled()) {

            log.info(
                    "OSV Scanner is disabled in configuration."
            );

            return ScannerResult.unavailable(
                    SCANNER_NAME,
                    "Scanner disabled in configuration"
            );
        }

        if (!sandboxManager.isAvailable()) {

            log.warn(
                    "Docker sandbox is unavailable for OSV scanner."
            );

            return ScannerResult.unavailable(
                    SCANNER_NAME,
                    "Docker sandbox is unavailable"
            );
        }

        /*
         * OSV-Scanner v1.9.2.
         *
         * --format json
         *      Produces JSON output.
         *
         * -r /workspace/repo
         *      Recursively scans the cloned repository.
         *
         * IMPORTANT:
         * Do not use --no-resolve or
         * --experimental-no-resolve here.
         *
         * The scanner must resolve dependency versions
         * so that dependencyVersion contains the actual
         * resolved version where available.
         *
         * IMPORTANT:
         * Do not use --output-file with the current
         * stdout-based execution path.
         */
        List<String> commandArgs = List.of(
                "--format",
                "json",
                "-r",
                "/workspace/repo"
        );

        Path fallbackReportPath =
                workspace.getHostPath()
                        .resolve(REPORT_FILE_NAME);

        log.info(
                "Starting OSV Scanner for scanId={}",
                scan.getId()
        );

        try {

            DockerExecutionResult executionResult =
                    sandboxManager.runInSandbox(
                            workspace,
                            scannerProperties
                                    .getOsv()
                                    .getImage(),
                            commandArgs,
                            true,
                            scannerProperties
                                    .getOsv()
                                    .getTimeoutSeconds()
                    );

            long durationMs =
                    System.currentTimeMillis()
                            - startTime;

            int exitCode =
                    executionResult.exitCode();

            /*
             * Exit code 128:
             *
             * OSV Scanner did not find any supported
             * package manifests/packages to scan.
             *
             * Treat this as a successful scan with
             * zero findings.
             */
            if (exitCode == 128) {

                log.info(
                        "OSV Scanner found no supported package "
                                + "manifests for scanId={}",
                        scan.getId()
                );

                return ScannerResult.success(
                        SCANNER_NAME,
                        List.of(),
                        durationMs
                );
            }

            /*
             * OSV Scanner:
             *
             * 0 = no vulnerabilities
             * 1 = vulnerabilities found
             *
             * Both are valid scanner outcomes.
             */
            if (exitCode != 0
                    && exitCode != 1) {

                String diagnostic =
                        buildDiagnosticMessage(
                                executionResult
                        );

                log.error(
                        "OSV Scanner execution failed with exit code {} "
                                + "for scanId={}: {}",
                        exitCode,
                        scan.getId(),
                        diagnostic
                );

                return ScannerResult.failure(
                        SCANNER_NAME,
                        "OSV Scanner failed (exit code "
                                + exitCode
                                + "): "
                                + diagnostic,
                        durationMs
                );
            }

            /*
             * Primary JSON source:
             *
             * OSV Scanner writes JSON to stdout.
             */
            String jsonContent =
                    executionResult.stdout() == null
                            ? ""
                            : executionResult.stdout().trim();

            /*
             * Backward-compatible fallback:
             *
             * Some older execution paths/tests may create
             * osv-report.json.
             */
            if (jsonContent.isBlank()
                    && Files.exists(fallbackReportPath)) {

                try {

                    jsonContent =
                            Files.readString(
                                    fallbackReportPath
                            ).trim();

                    log.debug(
                            "Using fallback OSV report file "
                                    + "for scanId={}",
                            scan.getId()
                    );

                } catch (Exception e) {

                    log.error(
                            "Failed to read fallback OSV report "
                                    + "for scanId={}: {}",
                            scan.getId(),
                            e.getMessage()
                    );

                    return ScannerResult.failure(
                            SCANNER_NAME,
                            "Failed to read OSV Scanner report: "
                                    + e.getMessage(),
                            durationMs
                    );
                }
            }

            /*
             * Exit code 0 with no JSON output means
             * no findings.
             */
            if (jsonContent.isBlank()
                    || jsonContent.equals("{}")
                    || jsonContent.equals("null")) {

                log.info(
                        "OSV Scanner completed for scanId={} findings=0",
                        scan.getId()
                );

                return ScannerResult.success(
                        SCANNER_NAME,
                        List.of(),
                        durationMs
                );
            }

            JsonNode rootNode;

            try {

                rootNode =
                        objectMapper.readTree(
                                jsonContent
                        );

            } catch (Exception e) {

                log.error(
                        "Failed to parse OSV Scanner JSON output "
                                + "for scanId={}: {}",
                        scan.getId(),
                        e.getMessage()
                );

                return ScannerResult.failure(
                        SCANNER_NAME,
                        "Failed to parse OSV Scanner JSON report: "
                                + e.getMessage(),
                        durationMs
                );
            }

            List<Finding> findings =
                    parseOsvResults(
                            rootNode,
                            scan
                    );

            log.info(
                    "OSV Scanner completed for scanId={} findings={}",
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
                            ? "Unknown sandbox error"
                            : e.getMessage();

            if (message
                    .toLowerCase()
                    .contains("timed out")) {

                log.error(
                        "OSV Scanner timed out for scanId={}: {}",
                        scan.getId(),
                        message
                );

                return ScannerResult.timeout(
                        SCANNER_NAME,
                        message,
                        durationMs
                );
            }

            log.error(
                    "OSV Scanner execution failed for scanId={}: {}",
                    scan.getId(),
                    message
            );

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
                    "Unexpected error during OSV scanning "
                            + "for scanId={}: {}",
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

        } finally {

            /*
             * Remove fallback report if one was created.
             */
            try {

                Files.deleteIfExists(
                        fallbackReportPath
                );

            } catch (Exception e) {

                log.debug(
                        "Could not delete fallback OSV report: {}",
                        e.getMessage()
                );
            }
        }
    }

    private String buildDiagnosticMessage(
            DockerExecutionResult executionResult) {

        String stderr =
                executionResult.stderr() == null
                        ? ""
                        : executionResult.stderr().trim();

        if (!stderr.isBlank()) {
            return stderr;
        }

        String stdout =
                executionResult.stdout() == null
                        ? ""
                        : executionResult.stdout().trim();

        if (!stdout.isBlank()) {
            return stdout;
        }

        return "OSV Scanner exited without diagnostic output";
    }

    private List<Finding> parseOsvResults(
            JsonNode rootNode,
            Scan scan) {

        List<Finding> findings =
                new ArrayList<>();

        if (rootNode == null
                || rootNode.isNull()) {

            return findings;
        }

        JsonNode resultsArray =
                rootNode.get("results");

        if (resultsArray == null
                || !resultsArray.isArray()) {

            return findings;
        }

        for (JsonNode resultNode :
                resultsArray) {

            String sourcePath = "";

            JsonNode sourceNode =
                    resultNode.get("source");

            if (sourceNode != null
                    && sourceNode.has("path")) {

                sourcePath =
                        sanitizeFilePath(
                                sourceNode
                                        .get("path")
                                        .asText()
                        );
            }

            JsonNode packagesArray =
                    resultNode.get("packages");

            if (packagesArray == null
                    || !packagesArray.isArray()) {

                continue;
            }

            for (JsonNode pkgNode :
                    packagesArray) {

                String pkgName = "";
                String pkgVersion = "";

                JsonNode packageInfo =
                        pkgNode.get("package");

                if (packageInfo != null
                        && packageInfo.isObject()) {

                    JsonNode nameNode =
                            packageInfo.get("name");

                    if (nameNode != null
                            && !nameNode.isNull()) {

                        pkgName =
                                nameNode.asText();
                    }

                    JsonNode versionNode =
                            packageInfo.get("version");

                    if (versionNode != null
                            && !versionNode.isNull()) {

                        pkgVersion =
                                versionNode.asText();
                    }
                }

                /*
                 * Do not convert an unknown version to "0".
                 *
                 * If OSV does not provide a version,
                 * keep it empty instead of inventing a value.
                 */
                if (pkgVersion == null) {
                    pkgVersion = "";
                }

                JsonNode vulnerabilitiesArray =
                        pkgNode.get("vulnerabilities");

                if (vulnerabilitiesArray == null
                        || !vulnerabilitiesArray.isArray()) {

                    continue;
                }

                for (JsonNode vulnNode :
                        vulnerabilitiesArray) {

                    String vulnId =
                            vulnNode.has("id")
                                    ? vulnNode
                                      .get("id")
                                      .asText()
                                    : "UNKNOWN-VULN";

                    String summary =
                            vulnNode.has("summary")
                                    ? vulnNode
                                      .get("summary")
                                      .asText()
                                    : "";

                    if (summary.isBlank()
                            && vulnNode.has("details")) {

                        summary =
                                vulnNode
                                        .get("details")
                                        .asText();
                    }

                    if (summary.length() > 500) {

                        summary =
                                summary.substring(
                                        0,
                                        497
                                ) + "...";
                    }

                    String primaryAlias =
                            vulnId;

                    JsonNode aliases =
                            vulnNode.get("aliases");

                    if (aliases != null
                            && aliases.isArray()) {

                        for (JsonNode alias :
                                aliases) {

                            String aliasValue =
                                    alias.asText();

                            if (aliasValue
                                    .startsWith("CVE-")) {

                                primaryAlias =
                                        aliasValue;

                                break;
                            }
                        }
                    }

                    String fixedVersion =
                            extractFixedVersion(
                                    vulnNode
                            );

                    Severity severity =
                            extractSeverity(
                                    vulnNode
                            );

                    String title =
                            !summary.isBlank()
                                    ? summary
                                    : "Vulnerability "
                                      + primaryAlias
                                      + " in "
                                      + pkgName;

                    String displayVersion =
                            pkgVersion.isBlank()
                                    ? "unknown"
                                    : pkgVersion;

                    String message =
                            String.format(
                                    "Dependency %s@%s is affected by %s (%s). Fixed in: %s",
                                    pkgName,
                                    displayVersion,
                                    primaryAlias,
                                    vulnId,
                                    fixedVersion != null
                                            ? fixedVersion
                                            : "None"
                            );

                    String fingerprint =
                            FindingFingerprintGenerator.generate(
                                    SCANNER_NAME,
                                    vulnId,
                                    sourcePath,
                                    null,
                                    pkgName,
                                    title + "| package version " + pkgVersion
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
                            FindingCategory.DEPENDENCY
                    );

                    finding.setSeverity(
                            severity
                    );

                    finding.setRuleId(
                            vulnId
                    );

                    finding.setVulnerabilityId(
                            primaryAlias
                    );

                    finding.setTitle(
                            title
                    );

                    finding.setMessage(
                            message
                    );

                    finding.setFilePath(
                            sourcePath
                    );

                    finding.setDependencyName(
                            pkgName
                    );

                    finding.setDependencyVersion(
                            pkgVersion
                    );

                    finding.setFixedVersion(
                            fixedVersion
                    );

                    finding.setFingerprint(
                            fingerprint
                    );

                    finding.setCreatedAt(
                            LocalDateTime.now()
                    );

                    findings.add(
                            finding
                    );
                }
            }
        }

        return findings;
    }

    private String extractFixedVersion(
            JsonNode vulnNode) {

        JsonNode affectedArray =
                vulnNode.get("affected");

        if (affectedArray == null
                || !affectedArray.isArray()) {

            return null;
        }

        for (JsonNode affected :
                affectedArray) {

            JsonNode ranges =
                    affected.get("ranges");

            if (ranges == null
                    || !ranges.isArray()) {

                continue;
            }

            for (JsonNode range :
                    ranges) {

                JsonNode events =
                        range.get("events");

                if (events == null
                        || !events.isArray()) {

                    continue;
                }

                for (JsonNode event :
                        events) {

                    if (event.has("fixed")) {

                        String fixed =
                                event
                                        .get("fixed")
                                        .asText();

                        if (!fixed.isBlank()) {

                            return fixed;
                        }
                    }
                }
            }
        }

        return null;
    }

    private Severity extractSeverity(
            JsonNode vulnNode) {

        if (vulnNode.has("database_specific")) {

            JsonNode databaseSpecific =
                    vulnNode.get(
                            "database_specific"
                    );

            if (databaseSpecific != null
                    && databaseSpecific.has("severity")) {

                String severity =
                        databaseSpecific
                                .get("severity")
                                .asText()
                                .toUpperCase();

                switch (severity) {

                    case "CRITICAL":
                        return Severity.CRITICAL;

                    case "HIGH":
                        return Severity.HIGH;

                    case "MODERATE":
                    case "MEDIUM":
                        return Severity.MEDIUM;

                    case "LOW":
                        return Severity.LOW;

                    default:
                        break;
                }
            }
        }

        if (vulnNode.has("severity")) {

            JsonNode severityNode =
                    vulnNode.get("severity");

            if (severityNode.isArray()
                    && !severityNode.isEmpty()) {

                JsonNode firstSeverity =
                        severityNode.get(0);

                if (firstSeverity.has("score")) {

                    String score =
                            firstSeverity
                                    .get("score")
                                    .asText();

                    if (score.contains("CVSS:3")) {

                        return Severity.HIGH;
                    }
                }
            }
        }

        return Severity.MEDIUM;
    }

    private String sanitizeFilePath(
            String rawPath) {

        if (rawPath == null) {
            return "";
        }

        String normalized =
                rawPath.replace('\\', '/');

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
}

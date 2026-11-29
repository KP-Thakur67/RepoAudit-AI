
        package com.repoaudit.worker.scanner.pmd;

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
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilderFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Component
public class PmdScanner implements Scanner {

    private static final String NAME = "PMD";

    private final SandboxManager sandboxManager;
    private final ScannerProperties properties;
    private final ProjectLanguageDetector languageDetector;

    public PmdScanner(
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

        Path repositoryPath = workspace.getRepositoryPath();

        boolean javaDetected =
                languageDetector.has(
                        repositoryPath,
                        ProjectLanguage.JAVA
                );

        System.out.println(
                "PMD DEBUG repositoryPath = "
                        + repositoryPath
        );

        System.out.println(
                "PMD DEBUG exists = "
                        + Files.exists(repositoryPath)
        );

        System.out.println(
                "PMD DEBUG pom.xml exists = "
                        + Files.exists(
                        repositoryPath.resolve("pom.xml")
                )
        );

        System.out.println(
                "PMD DEBUG javaDetected = "
                        + javaDetected
        );

        if (!javaDetected) {

            return ScannerResult.unavailable(
                    NAME,
                    "Project does not contain Java"
            );
        }

        if (!properties.getPmd().isEnabled()) {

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

        Path report =
                workspace.getHostPath()
                        .resolve(
                                "pmd-report.xml"
                        );

        try {

            DockerExecutionResult result =
                    sandboxManager.runInSandbox(
                            workspace,
                            properties
                                    .getPmd()
                                    .getImage(),
                            List.of(
                                    "check",
                                    "-d",
                                    "/workspace/repo",
                                    "-R",
                                    "rulesets/java/quickstart.xml",
                                    "-f",
                                    "xml",
                                    "-r",
                                    "/workspace/pmd-report.xml"
                            ),
                            false,
                            properties
                                    .getPmd()
                                    .getTimeoutSeconds()
                    );

            long duration =
                    System.currentTimeMillis()
                            - start;

            /*
             * PMD returns 4 when violations are found.
             */
            if (result.exitCode() != 0
                    && result.exitCode() != 4) {

                return ScannerResult.failure(
                        NAME,
                        diagnostic(result),
                        duration
                );
            }

            if (!Files.exists(report)) {

                return ScannerResult.success(
                        NAME,
                        List.of(),
                        duration
                );
            }

            return ScannerResult.success(
                    NAME,
                    parse(report, scan),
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
                    "Failed to parse PMD report: "
                            + e.getMessage(),
                    System.currentTimeMillis()
                            - start
            );

        } finally {

            try {
                Files.deleteIfExists(report);
            } catch (Exception ignored) {
                // Cleanup failure must not fail the scan.
            }
        }
    }

    private List<Finding> parse(
            Path report,
            Scan scan) throws Exception {

        DocumentBuilderFactory factory =
                DocumentBuilderFactory.newInstance();

        /*
         * Prevent XML external entity attacks.
         */
        factory.setFeature(
                "http://apache.org/xml/features/disallow-doctype-decl",
                true
        );

        factory.setFeature(
                "http://xml.org/sax/features/external-general-entities",
                false
        );

        factory.setFeature(
                "http://xml.org/sax/features/external-parameter-entities",
                false
        );

        Document document =
                factory
                        .newDocumentBuilder()
                        .parse(
                                report.toFile()
                        );

        NodeList files =
                document.getElementsByTagName(
                        "file"
                );

        List<Finding> findings =
                new ArrayList<>();

        for (int i = 0;
             i < files.getLength();
             i++) {

            Element file =
                    (Element) files.item(i);

            String path =
                    sanitize(
                            file.getAttribute(
                                    "name"
                            )
                    );

            NodeList violations =
                    file.getElementsByTagName(
                            "violation"
                    );

            for (int j = 0;
                 j < violations.getLength();
                 j++) {

                Element violation =
                        (Element) violations.item(j);

                String rule =
                        violation.getAttribute(
                                "rule"
                        );

                if (rule.isBlank()) {

                    rule =
                            violation.getAttribute(
                                    "ruleSet"
                            );
                }

                String message =
                        violation.getTextContent()
                                .trim();

                int line =
                        parseInt(
                                violation.getAttribute(
                                        "beginline"
                                )
                        );

                int endLine =
                        parseInt(
                                violation.getAttribute(
                                        "endline"
                                )
                        );

                int priority =
                        parseInt(
                                violation.getAttribute(
                                        "priority"
                                )
                        );

                Severity severity =
                        switch (priority) {

                            case 1, 2 ->
                                    Severity.HIGH;

                            case 3 ->
                                    Severity.MEDIUM;

                            case 4 ->
                                    Severity.LOW;

                            default ->
                                    Severity.INFO;
                        };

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
                        rule.isBlank()
                                ? "pmd"
                                : rule
                );

                finding.setTitle(
                        rule.isBlank()
                                ? "PMD violation"
                                : rule
                );

                finding.setMessage(
                        message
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
                                finding.getRuleId(),
                                path,
                                line,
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
        }

        return findings;
    }

    private int parseInt(
            String value) {

        try {
            return Integer.parseInt(value);
        } catch (Exception e) {
            return 0;
        }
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

        return "PMD failed (exit code "
                + result.exitCode()
                + "): "
                + (stderr.isBlank()
                ? stdout
                : stderr);
    }
}


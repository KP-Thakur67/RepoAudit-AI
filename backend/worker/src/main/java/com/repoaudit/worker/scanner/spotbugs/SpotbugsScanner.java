
        package com.repoaudit.worker.scanner.spotbugs;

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
public class SpotbugsScanner implements Scanner {

    private static final String NAME = "SpotBugs";

    private final SandboxManager sandboxManager;
    private final ScannerProperties properties;
    private final ProjectLanguageDetector languageDetector;

    public SpotbugsScanner(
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


        boolean javaDetected =
                languageDetector.has(
                        repository,
                        ProjectLanguage.JAVA
                );

        System.out.println(
                "SpotBugs DEBUG repositoryPath = "
                        + repository
        );

        System.out.println(
                "SpotBugs DEBUG exists = "
                        + Files.exists(repository)
        );

        System.out.println(
                "SpotBugs DEBUG pom.xml exists = "
                        + Files.exists(
                        repository.resolve("pom.xml")
                )
        );

        System.out.println(
                "SpotBugs DEBUG javaDetected = "
                        + javaDetected
        );

        if (!javaDetected) {

            return ScannerResult.unavailable(
                    NAME,
                    "Project does not contain Java"
            );

        }

        if (!properties.getSpotbugs().isEnabled()) {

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

        Path classes =
                locateClasses(repository);

        /*
         * Do not build untrusted repositories.
         * SpotBugs only runs when already compiled
         * classes are available.
         */
        if (classes == null) {

            return ScannerResult.unavailable(
                    NAME,
                    "Compiled Java classes were not found; SpotBugs does not execute an untrusted project build"
            );
        }

        Path report =
                workspace.getHostPath()
                        .resolve(
                                "spotbugs-report.xml"
                        );

        try {

            String relativeClasses =
                    repository
                            .relativize(classes)
                            .toString()
                            .replace(
                                    '\\',
                                    '/'
                            );

            DockerExecutionResult result =
                    sandboxManager.runInSandbox(
                            workspace,
                            properties
                                    .getSpotbugs()
                                    .getImage(),
                            List.of(
                                    "-textui",
                                    "-xml:withMessages",
                                    "-output",
                                    "/workspace/spotbugs-report.xml",
                                    "/workspace/repo/"
                                            + relativeClasses
                            ),
                            false,
                            properties
                                    .getSpotbugs()
                                    .getTimeoutSeconds()
                    );

            long duration =
                    System.currentTimeMillis()
                            - start;

            if (result.exitCode() != 0
                    && result.exitCode() != 1) {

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
                    "Failed to parse SpotBugs report: "
                            + e.getMessage(),
                    System.currentTimeMillis()
                            - start
            );

        } finally {

            try {
                Files.deleteIfExists(report);
            } catch (Exception ignored) {
                // Cleanup failure must not affect scanner result.
            }
        }
    }

    private Path locateClasses(
            Path repository) {

        Path[] candidates = {

                repository.resolve(
                        "target/classes"
                ),

                repository.resolve(
                        "build/classes/java/main"
                ),

                repository.resolve(
                        "build/classes"
                )
        };

        for (Path candidate : candidates) {

            if (Files.isDirectory(candidate)) {
                return candidate;
            }
        }

        return null;
    }

    private List<Finding> parse(
            Path report,
            Scan scan) throws Exception {

        DocumentBuilderFactory factory =
                DocumentBuilderFactory.newInstance();

        /*
         * Disable external entity processing.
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

        NodeList bugs =
                document.getElementsByTagName(
                        "BugInstance"
                );

        List<Finding> findings =
                new ArrayList<>();

        for (int i = 0;
             i < bugs.getLength();
             i++) {

            Element bug =
                    (Element) bugs.item(i);

            String type =
                    bug.getAttribute(
                            "type"
                    );

            String priority =
                    bug.getAttribute(
                            "priority"
                    );

            NodeList sourceLines =
                    bug.getElementsByTagName(
                            "SourceLine"
                    );

            String path = "";
            int line = 0;

            if (sourceLines.getLength() > 0) {

                Element sourceLine =
                        (Element) sourceLines.item(0);

                path =
                        sanitize(
                                sourceLine.getAttribute(
                                        "sourcepath"
                                )
                        );

                line =
                        parseInt(
                                sourceLine.getAttribute(
                                        "start"
                                )
                        );
            }

            String longMessage =
                    bug.getAttribute(
                            "longMessage"
                    );

            String shortMessage =
                    bug.getAttribute(
                            "shortMessage"
                    );

            String title =
                    shortMessage.isBlank()
                            ? type
                            : shortMessage;

            Severity severity =
                    switch (priority) {

                        case "1" ->
                                Severity.CRITICAL;

                        case "2" ->
                                Severity.HIGH;

                        case "3" ->
                                Severity.MEDIUM;

                        default ->
                                Severity.LOW;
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
                    type.isBlank()
                            ? "spotbugs"
                            : type
            );

            finding.setTitle(
                    title
            );

            finding.setMessage(
                    longMessage.isBlank()
                            ? title
                            : longMessage
            );

            finding.setFilePath(
                    path
            );

            finding.setLineStart(
                    line == 0
                            ? null
                            : line
            );

            finding.setFingerprint(
                    FindingFingerprintGenerator.generate(
                            NAME,
                            finding.getRuleId(),
                            path,
                            line,
                            null,
                            finding.getMessage()
                    )
            );

            finding.setCreatedAt(
                    LocalDateTime.now()
            );

            findings.add(
                    finding
            );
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

        return "SpotBugs failed (exit code "
                + result.exitCode()
                + "): "
                + (stderr.isBlank()
                ? stdout
                : stderr);
    }
}


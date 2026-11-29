package com.repoaudit.worker.scanner.documentation;

import com.repoaudit.shared.entity.Finding;
import com.repoaudit.shared.entity.Scan;
import com.repoaudit.shared.enums.FindingCategory;
import com.repoaudit.shared.enums.Severity;
import com.repoaudit.shared.util.FindingFingerprintGenerator;
import com.repoaudit.worker.scanner.Scanner;
import com.repoaudit.worker.scanner.ScannerResult;
import com.repoaudit.worker.sandbox.SandboxWorkspace;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
public class DocumentationScanner implements Scanner {

    private static final String NAME = "Documentation";

    private static final int MAX_FILES = 50_000;
    private static final int MAX_DOCUMENTS = 500;
    private static final long MAX_FILE_BYTES = 512 * 1024L;
    private static final int SHORT_README_CHAR_LIMIT = 80;

    private static final Pattern MARKDOWN_LINK =
            Pattern.compile("!?(?:\\[[^\\]]*\\])\\(([^)]+)\\)");

    private static final Pattern HEADING =
            Pattern.compile("^(#{1,6})\\s+(.+?)\\s*#*\\s*$");

    private static final Pattern TODO =
            Pattern.compile("(?i)\\b(?:TODO|FIXME)\\b");

    private static final Pattern PLACEHOLDER =
            Pattern.compile(
                    "(?i)\\b(?:lorem ipsum|your[_ -]?(?:username|name|email|api[_ -]?key|token|password)|replace[_ -]?me|example[_ -]?value|change[_ -]?me|coming[_ -]?soon|insert[_ -]?here)\\b"
            );

    private static final List<String> README_FILES = List.of(
            "readme.md",
            "readme",
            "readme.txt"
    );

    private static final List<String> REQUIRED_README_SECTIONS = List.of(
            "installation",
            "usage"
    );

    private static final List<String> SKIPPED_DIRECTORIES = List.of(
            ".git",
            ".github",
            "node_modules",
            "target",
            "build",
            "dist",
            "out",
            "coverage",
            ".next",
            ".gradle",
            "vendor",
            "generated",
            "generated-sources",
            "generated-test-sources"
    );

    @Override
    public String getName() {
        return NAME;
    }

    @Override
    public ScannerResult scan(
            SandboxWorkspace workspace,
            Scan scan) {

        long start = System.currentTimeMillis();

        if (workspace == null
                || workspace.getRepositoryPath() == null) {

            return ScannerResult.unavailable(
                    NAME,
                    "Repository workspace is unavailable"
            );
        }

        Path repository = workspace.getRepositoryPath();

        if (!Files.isDirectory(repository)) {
            return ScannerResult.unavailable(
                    NAME,
                    "Repository directory does not exist"
            );
        }

        try {
            List<Path> documents = collectDocuments(repository);

            if (documents.isEmpty()) {
                return ScannerResult.success(
                        NAME,
                        List.of(),
                        elapsed(start)
                );
            }

            List<Finding> findings = new ArrayList<>();

            for (Path document : documents) {
                try {
                    analyzeDocument(
                            repository,
                            document,
                            scan,
                            findings
                    );
                } catch (IOException ignored) {
                }
            }

            try {
                analyzeReadmeSections(
                        repository,
                        documents,
                        scan,
                        findings
                );
            } catch (IOException ignored) {
            }

            return ScannerResult.success(
                    NAME,
                    findings,
                    elapsed(start)
            );

        } catch (IOException e) {
            return ScannerResult.failure(
                    NAME,
                    "Failed to inspect documentation: "
                            + safeMessage(e.getMessage()),
                    elapsed(start)
            );
        } catch (Exception e) {
            return ScannerResult.failure(
                    NAME,
                    "Documentation scan failed: "
                            + safeMessage(e.getMessage()),
                    elapsed(start)
            );
        }
    }

    private List<Path> collectDocuments(Path repository)
            throws IOException {

        List<Path> documents = new ArrayList<>();
        int[] visitedFiles = {0};

        Files.walkFileTree(
                repository,
                Set.of(),
                20,
                new SimpleFileVisitor<>() {

                    @Override
                    public FileVisitResult preVisitDirectory(
                            Path dir,
                            BasicFileAttributes attrs) {

                        if (isSkippedDirectory(repository, dir)) {
                            return FileVisitResult.SKIP_SUBTREE;
                        }

                        return FileVisitResult.CONTINUE;
                    }

                    @Override
                    public FileVisitResult visitFile(
                            Path file,
                            BasicFileAttributes attrs) {

                        if (++visitedFiles[0] > MAX_FILES) {
                            return FileVisitResult.TERMINATE;
                        }

                        if (documents.size() >= MAX_DOCUMENTS) {
                            return FileVisitResult.TERMINATE;
                        }

                        if (attrs.isSymbolicLink()
                                || !attrs.isRegularFile()) {
                            return FileVisitResult.CONTINUE;
                        }

                        if (isDocumentationFile(repository, file)) {
                            try {
                                if (Files.size(file) <= MAX_FILE_BYTES) {
                                    documents.add(file);
                                }
                            } catch (IOException ignored) {
                            }
                        }

                        return FileVisitResult.CONTINUE;
                    }

                    @Override
                    public FileVisitResult visitFileFailed(
                            Path file,
                            IOException exc) {
                        return FileVisitResult.CONTINUE;
                    }
                }
        );

        return documents;
    }

    private boolean isDocumentationFile(
            Path repository,
            Path file) {

        Path relative = repository.relativize(file);

        String normalized = relative.toString()
                .replace('\\', '/')
                .toLowerCase(Locale.ROOT);

        String fileName = file.getFileName()
                .toString()
                .toLowerCase(Locale.ROOT);

        if (relative.getNameCount() == 1
                && README_FILES.contains(fileName)) {
            return true;
        }

        if (relative.getNameCount() == 1
                && Set.of(
                "contributing.md",
                "security.md",
                "code_of_conduct.md"
        ).contains(fileName)) {
            return true;
        }

        return normalized.startsWith("docs/")
                && fileName.endsWith(".md");
    }

    private boolean isSkippedDirectory(
            Path repository,
            Path directory) {

        if (repository.equals(directory)) {
            return false;
        }

        Path relative = repository.relativize(directory);

        for (Path part : relative) {
            String name = part.toString()
                    .toLowerCase(Locale.ROOT);

            if (SKIPPED_DIRECTORIES.contains(name)) {
                return true;
            }
        }

        return false;
    }

    private void analyzeDocument(
            Path repository,
            Path document,
            Scan scan,
            List<Finding> findings)
            throws IOException {

        String content = Files.readString(
                document,
                StandardCharsets.UTF_8
        );

        String relativePath = relativePath(
                repository,
                document
        );

        if (content.trim().isEmpty()) {
            findings.add(
                    finding(
                            scan,
                            "DOC-EMPTY-FILE",
                            Severity.LOW,
                            "Empty documentation file",
                            "Documentation file contains no meaningful content.",
                            relativePath,
                            1
                    )
            );
            return;
        }

        if (isReadme(document)
                && content.replaceAll("\\s+", "").length()
                < SHORT_README_CHAR_LIMIT) {

            findings.add(
                    finding(
                            scan,
                            "DOC-SHORT-README",
                            Severity.LOW,
                            "README is too short",
                            "README contains very little meaningful content and may not explain the project sufficiently.",
                            relativePath,
                            1
                    )
            );
        }

        List<String> lines = content.lines().toList();

        analyzeMarkdownStructure(
                repository,
                document,
                scan,
                lines,
                findings
        );

        analyzeLinks(
                repository,
                document,
                scan,
                lines,
                findings
        );

        analyzeTodoAndPlaceholders(
                scan,
                relativePath,
                lines,
                findings
        );
    }

    private void analyzeMarkdownStructure(
            Path repository,
            Path document,
            Scan scan,
            List<String> lines,
            List<Finding> findings) {

        boolean inFence = false;
        String fenceMarker = null;

        List<HeadingInfo> headings = new ArrayList<>();

        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);

            String trimmed = line.trim();

            if (trimmed.startsWith("```")
                    || trimmed.startsWith("~~~")) {

                String marker = trimmed.substring(0, 3);

                if (!inFence) {
                    inFence = true;
                    fenceMarker = marker;
                } else if (marker.equals(fenceMarker)) {
                    inFence = false;
                    fenceMarker = null;
                }

                continue;
            }

            if (inFence) {
                continue;
            }

            Matcher matcher = HEADING.matcher(line);

            if (matcher.matches()) {
                int level = matcher.group(1).length();
                String title = matcher.group(2).trim();

                headings.add(
                        new HeadingInfo(
                                i,
                                level,
                                title
                        )
                );
            }

            if (line.endsWith("  ")) {
                findings.add(
                        finding(
                                scan,
                                "DOC-MARKDOWN",
                                Severity.INFO,
                                "Trailing Markdown whitespace",
                                "Line contains trailing spaces that can create unintended Markdown line breaks.",
                                relativePath(repository, document),
                                i + 1
                        )
                );
            }

            if (line.contains("\t")) {
                findings.add(
                        finding(
                                scan,
                                "DOC-MARKDOWN",
                                Severity.INFO,
                                "Tab character in documentation",
                                "Documentation contains a tab character outside a fenced code block.",
                                relativePath(repository, document),
                                i + 1
                        )
                );
            }

            if (hasDeterministicGrammarIssue(line)) {
                findings.add(
                        finding(
                                scan,
                                "DOC-MARKDOWN",
                                Severity.LOW,
                                "Possible grammar or style issue",
                                "Line contains a common spelling or sentence-style issue that should be reviewed.",
                                relativePath(repository, document),
                                i + 1
                        )
                );
            }
        }

        if (inFence) {
            findings.add(
                    finding(
                            scan,
                            "DOC-MARKDOWN",
                            Severity.LOW,
                            "Unclosed Markdown code fence",
                            "Documentation contains a fenced code block that is not closed.",
                            relativePath(repository, document),
                            lines.size()
                    )
            );
        }

        for (int i = 0; i < headings.size(); i++) {
            HeadingInfo heading = headings.get(i);

            int nextHeadingIndex = lines.size();

            if (i + 1 < headings.size()) {
                nextHeadingIndex = headings.get(i + 1).lineIndex();
            }

            boolean hasMeaningfulContent = false;

            for (int lineIndex = heading.lineIndex() + 1;
                 lineIndex < nextHeadingIndex;
                 lineIndex++) {

                String value = lines.get(lineIndex).trim();

                if (value.isEmpty()
                        || value.matches("[-*_`\\s]+")) {
                    continue;
                }

                hasMeaningfulContent = true;
                break;
            }

            if (!hasMeaningfulContent) {
                findings.add(
                        finding(
                                scan,
                                "DOC-EMPTY-SECTION",
                                Severity.LOW,
                                "Empty documentation section",
                                "Markdown heading has no meaningful content before the next section.",
                                relativePath(repository, document),
                                heading.lineIndex() + 1
                        )
                );
            }
        }
    }

    private void analyzeLinks(
            Path repository,
            Path document,
            Scan scan,
            List<String> lines,
            List<Finding> findings) {

        boolean inFence = false;
        String fenceMarker = null;

        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            String trimmed = line.trim();

            if (trimmed.startsWith("```")
                    || trimmed.startsWith("~~~")) {

                String marker = trimmed.substring(0, 3);

                if (!inFence) {
                    inFence = true;
                    fenceMarker = marker;
                } else if (marker.equals(fenceMarker)) {
                    inFence = false;
                    fenceMarker = null;
                }

                continue;
            }

            if (inFence) {
                continue;
            }

            Matcher matcher =
                    MARKDOWN_LINK.matcher(line);

            while (matcher.find()) {
                String target = matcher.group(1).trim();

                if (target.startsWith("<")
                        && target.endsWith(">")) {
                    target = target.substring(
                            1,
                            target.length() - 1
                    );
                }

                int spaceIndex = target.indexOf(' ');

                if (spaceIndex > 0) {
                    target = target.substring(0, spaceIndex);
                }

                if (isExternalLink(target)
                        || target.startsWith("#")) {
                    continue;
                }

                String pathPart = target;

                int fragmentIndex = pathPart.indexOf('#');
                if (fragmentIndex >= 0) {
                    pathPart =
                            pathPart.substring(0, fragmentIndex);
                }

                int queryIndex = pathPart.indexOf('?');
                if (queryIndex >= 0) {
                    pathPart =
                            pathPart.substring(0, queryIndex);
                }

                if (pathPart.isBlank()) {
                    continue;
                }

                try {
                    pathPart = URLDecoder.decode(
                            pathPart,
                            StandardCharsets.UTF_8
                    );
                } catch (IllegalArgumentException ignored) {
                }

                Path targetPath;

                if (pathPart.startsWith("/")) {
                    targetPath =
                            repository.resolve(
                                    pathPart.substring(1)
                            );
                } else {
                    targetPath =
                            document.getParent()
                                    .resolve(pathPart);
                }

                targetPath = targetPath.normalize();

                if (!targetPath.startsWith(
                        repository.normalize()
                )) {
                    findings.add(
                            finding(
                                    scan,
                                    "DOC-BROKEN-LINK",
                                    Severity.MEDIUM,
                                    "Unsafe local documentation link",
                                    "Documentation link resolves outside the repository.",
                                    relativePath(repository, document),
                                    i + 1
                            )
                    );
                    continue;
                }

                if (!Files.exists(targetPath)) {
                    findings.add(
                            finding(
                                    scan,
                                    "DOC-BROKEN-LINK",
                                    Severity.LOW,
                                    "Broken local documentation link",
                                    "Documentation link target does not exist in the repository: "
                                            + pathPart,
                                    relativePath(repository, document),
                                    i + 1
                            )
                    );
                }
            }
        }
    }

    private void analyzeTodoAndPlaceholders(
            Scan scan,
            String relativePath,
            List<String> lines,
            List<Finding> findings) {

        boolean inFence = false;
        String fenceMarker = null;

        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            String trimmed = line.trim();

            if (trimmed.startsWith("```")
                    || trimmed.startsWith("~~~")) {

                String marker = trimmed.substring(0, 3);

                if (!inFence) {
                    inFence = true;
                    fenceMarker = marker;
                } else if (marker.equals(fenceMarker)) {
                    inFence = false;
                    fenceMarker = null;
                }

                continue;
            }

            if (inFence) {
                continue;
            }

            if (TODO.matcher(line).find()) {
                findings.add(
                        finding(
                                scan,
                                "DOC-TODO",
                                Severity.LOW,
                                "Unresolved documentation TODO",
                                "Documentation contains TODO/FIXME text that may indicate incomplete documentation.",
                                relativePath,
                                i + 1
                        )
                );
            }

            if (PLACEHOLDER.matcher(line).find()) {
                findings.add(
                        finding(
                                scan,
                                "DOC-PLACEHOLDER",
                                Severity.LOW,
                                "Placeholder documentation text",
                                "Documentation contains placeholder text that should be replaced before publication.",
                                relativePath,
                                i + 1
                        )
                );
            }
        }
    }

    private void analyzeReadmeSections(
            Path repository,
            List<Path> documents,
            Scan scan,
            List<Finding> findings) throws IOException {

        Path readme = documents.stream()
                .filter(this::isReadme)
                .findFirst()
                .orElse(null);

        if (readme == null) {
            return;
        }

        String content = Files.readString(
                readme,
                StandardCharsets.UTF_8
        );

        Set<String> headings = new HashSet<>();

        for (String line : content.lines().toList()) {
            Matcher matcher = HEADING.matcher(line);

            if (matcher.matches()) {
                headings.add(
                        normalizeHeading(
                                matcher.group(2)
                        )
                );
            }
        }

        String relativePath =
                relativePath(repository, readme);

        for (String required : REQUIRED_README_SECTIONS) {
            if (!containsSection(headings, required)) {
                findings.add(
                        finding(
                                scan,
                                "DOC-MISSING-SECTION",
                                Severity.LOW,
                                "README is missing an important section",
                                "README does not contain the required "
                                        + required
                                        + " section.",
                                relativePath,
                                1
                        )
                );
            }
        }
    }

    private boolean containsSection(
            Set<String> headings,
            String required) {

        for (String heading : headings) {
            if (heading.equals(required)
                    || heading.contains(required)) {
                return true;
            }
        }

        return false;
    }

    private boolean hasDeterministicGrammarIssue(
            String line) {

        String value = line.trim();

        if (value.isEmpty()
                || value.startsWith("#")
                || value.startsWith("-")
                || value.startsWith("*")
                || value.startsWith(">")
                || value.startsWith("|")
                || value.startsWith("```")
                || value.startsWith("~~~")) {
            return false;
        }

        String lower =
                value.toLowerCase(Locale.ROOT);

        List<String> commonMisspellings = List.of(
                "teh",
                "recieve",
                "seperate",
                "occured",
                "definately",
                "adress",
                "enviroment",
                "dependancy",
                "succesful",
                "paramater",
                "acheive",
                "wich",
                "untill",
                "begining",
                "responsiblity"
        );

        for (String word : commonMisspellings) {
            if (Pattern.compile(
                    "\\b" + Pattern.quote(word) + "\\b"
            ).matcher(lower).find()) {
                return true;
            }
        }

        return lower.matches(".*\\s{2,}.*");
    }

    private boolean isReadme(Path file) {
        String name = file.getFileName()
                .toString()
                .toLowerCase(Locale.ROOT);

        return README_FILES.contains(name);
    }

    private boolean isExternalLink(String target) {
        String lower =
                target.toLowerCase(Locale.ROOT);

        return lower.startsWith("http://")
                || lower.startsWith("https://")
                || lower.startsWith("mailto:")
                || lower.startsWith("tel:")
                || lower.startsWith("ftp://");
    }

    private String normalizeHeading(String value) {
        return value
                .replaceAll("[`*_~]", "")
                .trim()
                .replaceAll("\\s+", " ")
                .toLowerCase(Locale.ROOT);
    }

    private String relativePath(
            Path repository,
            Path file) {

        return repository.relativize(file)
                .toString()
                .replace('\\', '/');
    }

    private Finding finding(
            Scan scan,
            String ruleId,
            Severity severity,
            String title,
            String message,
            String filePath,
            int line) {

        Finding finding = new Finding();

        finding.setScanId(scan.getId());
        finding.setScanner(NAME);
        finding.setCategory(FindingCategory.DOCUMENTATION);
        finding.setSeverity(severity);
        finding.setRuleId(ruleId);
        finding.setTitle(title);
        finding.setMessage(message);
        finding.setFilePath(filePath);
        finding.setLineStart(line);
        finding.setLineEnd(line);
        finding.setFingerprint(
                FindingFingerprintGenerator.generate(
                        NAME,
                        ruleId,
                        filePath,
                        line,
                        null,
                        message
                )
        );

        return finding;
    }

    private long elapsed(long start) {
        return System.currentTimeMillis() - start;
    }

    private String safeMessage(String message) {
        return message == null || message.isBlank()
                ? "unknown error"
                : message;
    }

    private record HeadingInfo(
            int lineIndex,
            int level,
            String title) {
    }
}

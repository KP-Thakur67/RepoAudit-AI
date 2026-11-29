package com.repoaudit.worker.language;

import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

@Component
public class ProjectLanguageDetector {

    private static final int MAX_FILES = 50_000;
    private static final int MAX_DEPTH = 20;

    public Set<ProjectLanguage> detect(Path repositoryPath) {

        if (repositoryPath == null || !Files.isDirectory(repositoryPath)) {
            return Set.of();
        }

        EnumSet<ProjectLanguage> languages =
                EnumSet.noneOf(ProjectLanguage.class);

        /*
         * Check common project manifests directly from the repository root.
         * This makes Maven/Gradle/Python/Node projects detectable even if
         * source files are not reached during file-tree traversal.
         */
        detectRootManifests(repositoryPath, languages);

        int[] visited = {0};

        try {
            Files.walkFileTree(
                    repositoryPath,
                    Set.of(),
                    MAX_DEPTH,
                    new SimpleFileVisitor<>() {

                        @Override
                        public FileVisitResult visitFile(
                                Path file,
                                BasicFileAttributes attrs) {

                            if (++visited[0] > MAX_FILES) {
                                return FileVisitResult.TERMINATE;
                            }

                            inspect(file, repositoryPath, languages);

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

        } catch (IOException ignored) {
            // Partial detection is safer than failing the scan.
        }

        return Set.copyOf(languages);
    }

    public boolean has(
            Path repositoryPath,
            ProjectLanguage language) {

        return detect(repositoryPath).contains(language);
    }

    private void detectRootManifests(
            Path repositoryPath,
            Set<ProjectLanguage> languages) {

        // Java / Maven
        if (Files.isRegularFile(repositoryPath.resolve("pom.xml"))
                || Files.isRegularFile(repositoryPath.resolve("build.gradle"))
                || Files.isRegularFile(repositoryPath.resolve("build.gradle.kts"))
                || Files.isRegularFile(repositoryPath.resolve("settings.gradle"))
                || Files.isRegularFile(repositoryPath.resolve("settings.gradle.kts"))
                || Files.isRegularFile(repositoryPath.resolve("gradlew"))) {

            languages.add(ProjectLanguage.JAVA);
        }

        // Java source directly under the repository.
        try {
            if (Files.exists(repositoryPath)) {
                try (var stream = Files.list(repositoryPath)) {
                    if (stream.anyMatch(path ->
                            Files.isRegularFile(path)
                                    && path.getFileName()
                                    .toString()
                                    .toLowerCase(Locale.ROOT)
                                    .endsWith(".java"))) {

                        languages.add(ProjectLanguage.JAVA);
                    }
                }
            }
        } catch (IOException ignored) {
            // Continue with normal recursive detection.
        }

        // TypeScript
        if (Files.isRegularFile(repositoryPath.resolve("tsconfig.json"))) {
            languages.add(ProjectLanguage.TYPESCRIPT);
        }

        // JavaScript / Node.js
        if (Files.isRegularFile(repositoryPath.resolve("package.json"))) {
            languages.add(ProjectLanguage.JAVASCRIPT);
        }

        // Python
        if (Files.isRegularFile(repositoryPath.resolve("pyproject.toml"))
                || Files.isRegularFile(repositoryPath.resolve("requirements.txt"))
                || Files.isRegularFile(repositoryPath.resolve("setup.py"))
                || Files.isRegularFile(repositoryPath.resolve("setup.cfg"))
                || Files.isRegularFile(repositoryPath.resolve("Pipfile"))
                || Files.isRegularFile(repositoryPath.resolve("poetry.lock"))) {

            languages.add(ProjectLanguage.PYTHON);
        }
    }

    private void inspect(
            Path file,
            Path root,
            Set<ProjectLanguage> languages) {

        String relative =
                root.relativize(file)
                        .toString()
                        .replace('\\', '/')
                        .toLowerCase(Locale.ROOT);

        String name =
                file.getFileName()
                        .toString()
                        .toLowerCase(Locale.ROOT);

        /*
         * JAVA
         */
        if (name.endsWith(".java")
                || isJavaManifest(name, relative)) {

            languages.add(ProjectLanguage.JAVA);
        }

        /*
         * TYPESCRIPT
         */
        if (name.endsWith(".ts")
                || name.endsWith(".tsx")
                || name.equals("tsconfig.json")) {

            languages.add(ProjectLanguage.TYPESCRIPT);
        }

        /*
         * JAVASCRIPT
         */
        if (name.endsWith(".js")
                || name.endsWith(".jsx")
                || name.endsWith(".mjs")
                || name.endsWith(".cjs")
                || name.equals("package.json")) {

            languages.add(ProjectLanguage.JAVASCRIPT);
        }

        /*
         * PYTHON
         */
        if (name.endsWith(".py")
                || isPythonManifest(name)) {

            languages.add(ProjectLanguage.PYTHON);
        }
    }

    private boolean isJavaManifest(
            String name,
            String relative) {

        return name.equals("pom.xml")
                || name.equals("build.gradle")
                || name.equals("build.gradle.kts")
                || name.equals("settings.gradle")
                || name.equals("settings.gradle.kts")
                || relative.equals("gradlew")
                || relative.endsWith("/gradlew");
    }

    private boolean isPythonManifest(String name) {

        return name.equals("pyproject.toml")
                || name.equals("requirements.txt")
                || name.equals("setup.py")
                || name.equals("setup.cfg")
                || name.equals("pipfile")
                || name.equals("poetry.lock");
    }
}
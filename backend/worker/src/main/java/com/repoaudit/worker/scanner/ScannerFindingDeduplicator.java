package com.repoaudit.worker.scanner;
import org.springframework.stereotype.Component;
import com.repoaudit.shared.entity.Finding;
import com.repoaudit.shared.enums.Severity;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Component
public class ScannerFindingDeduplicator {

    public List<Finding> deduplicate(
            List<Finding> findings) {

        Map<String, Finding> unique =
                new LinkedHashMap<>();

        if (findings == null) {
            return List.of();
        }

        for (Finding finding : findings) {

            if (finding == null) {
                continue;
            }

            String key = buildKey(finding);

            Finding existing =
                    unique.get(key);

            if (existing == null) {
                unique.put(key, finding);
            } else {
                merge(existing, finding);
            }
        }

        return new ArrayList<>(
                unique.values()
        );
    }

    private String buildKey(Finding finding) {

        String vulnerability =
                normalize(
                        finding.getVulnerabilityId()
                );

        String rule =
                normalize(
                        finding.getRuleId()
                );

        String dependency =
                normalize(
                        finding.getDependencyName()
                );

        String dependencyVersion = normalize(finding.getDependencyVersion());

        String path =
                normalizePath(
                        finding.getFilePath()
                );

        String title =
                normalize(
                        finding.getTitle()
                );

        /*
         * Vulnerability identity is stronger than
         * scanner identity.
         */
        if (!vulnerability.isBlank()) {

            return "vuln|"
                    + vulnerability
                    + "|"
                    + dependency
                    + "|"
                    + dependencyVersion
                    + "|"
                    + path;
        }

        /*
         * Static-analysis rule + location.
         */
        if (!rule.isBlank()
                && !path.isBlank()) {

            return "rule|"
                    + rule
                    + "|"
                    + path
                    + "|"
                    + safeInt(
                    finding.getLineStart()
            );
        }

        /*
         * Dependency identity.
         */
        if (!dependency.isBlank()) {

            return "dep|"
                    + dependency
                    + "|"
                    + normalize(
                    finding.getDependencyVersion()
            )
                    + "|"
                    + path;
        }

        /*
         * Generic fallback.
         */
        return "finding|"
                + normalize(
                finding.getCategory() == null
                        ? null
                        : finding.getCategory().name()
        )
                + "|"
                + path
                + "|"
                + safeInt(
                finding.getLineStart()
        )
                + "|"
                + title;
    }

    private void merge(
            Finding target,
            Finding duplicate) {

        if (severityRank(
                duplicate.getSeverity()
        ) > severityRank(
                target.getSeverity()
        )) {

            target.setSeverity(
                    duplicate.getSeverity()
            );
        }

        target.setScanner(
                mergeScanners(
                        target.getScanner(),
                        duplicate.getScanner()
                )
        );

        if (blank(target.getRuleId())) {
            target.setRuleId(
                    duplicate.getRuleId()
            );
        }

        if (blank(target.getMessage())) {
            target.setMessage(
                    duplicate.getMessage()
            );
        }

        if (blank(target.getTitle())) {
            target.setTitle(
                    duplicate.getTitle()
            );
        }

        if (blank(target.getVulnerabilityId())) {
            target.setVulnerabilityId(
                    duplicate.getVulnerabilityId()
            );
        }

        if (blank(target.getFixedVersion())) {
            target.setFixedVersion(
                    duplicate.getFixedVersion()
            );
        }

        if (blank(target.getDependencyVersion())) {
            target.setDependencyVersion(
                    duplicate.getDependencyVersion()
            );
        }

        if (target.getLineStart() == null) {
            target.setLineStart(
                    duplicate.getLineStart()
            );
        }

        if (target.getLineEnd() == null) {
            target.setLineEnd(
                    duplicate.getLineEnd()
            );
        }
    }

    private String mergeScanners(
            String first,
            String second) {

        if (blank(first)) {
            return second;
        }

        if (blank(second)
                || first.equals(second)) {

            return first;
        }

        for (String scanner :
                first.split("\\s*,\\s*")) {

            if (scanner.equals(second)) {
                return first;
            }
        }

        String merged =
                first + ", " + second;

        /*
         * Finding.scanner currently has a
         * VARCHAR(50) constraint.
         */
        return merged.length() <= 50
                ? merged
                : merged.substring(0, 50);
    }

    private int severityRank(
            Severity severity) {

        if (severity == null) {
            return 0;
        }

        return switch (severity) {

            case CRITICAL -> 5;
            case HIGH -> 4;
            case MEDIUM -> 3;
            case LOW -> 2;
            case INFO -> 1;
        };
    }

    private String normalizePath(
            String value) {

        return normalize(value)
                .replace(
                        "/workspace/repo/",
                        ""
                )
                .replace(
                        "/workspace/",
                        ""
                );
    }

    private String normalize(
            String value) {

        return value == null
                ? ""
                : value
                  .trim()
                  .toLowerCase(Locale.ROOT)
                  .replaceAll(
                          "\\s+",
                          " "
                  );
    }

    private boolean blank(
            String value) {

        return value == null
                || value.isBlank();
    }

    private int safeInt(
            Integer value) {

        return value == null
                ? 0
                : value;
    }
}


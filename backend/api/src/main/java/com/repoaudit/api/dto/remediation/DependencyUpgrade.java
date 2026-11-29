package com.repoaudit.api.dto.remediation;

public record DependencyUpgrade(
        String packageName,
        String currentVersion,
        String fixedVersion,
        String packageFile,
        String change,
        String compatibilityNotes
) {
}


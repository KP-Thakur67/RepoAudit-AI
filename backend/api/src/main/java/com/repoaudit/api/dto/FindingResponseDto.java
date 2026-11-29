package com.repoaudit.api.dto;

import com.repoaudit.shared.entity.Finding;
import com.repoaudit.shared.enums.FindingCategory;
import com.repoaudit.shared.enums.Severity;

import java.time.LocalDateTime;
import java.util.UUID;

public record FindingResponseDto(
        UUID id,
        UUID scanId,
        String scanner,
        FindingCategory category,
        Severity severity,
        String ruleId,
        String title,
        String message,
        String filePath,
        Integer lineStart,
        Integer lineEnd,
        String dependencyName,
        String dependencyVersion,
        String fixedVersion,
        String vulnerabilityId,
        String fingerprint,
        LocalDateTime createdAt
) {

    public static FindingResponseDto from(
            Finding finding) {

        return new FindingResponseDto(
                finding.getId(),
                finding.getScanId(),
                finding.getScanner(),
                finding.getCategory(),
                finding.getSeverity(),
                finding.getRuleId(),
                finding.getTitle(),
                finding.getMessage(),
                finding.getFilePath(),
                finding.getLineStart(),
                finding.getLineEnd(),
                finding.getDependencyName(),
                finding.getDependencyVersion(),
                finding.getFixedVersion(),
                finding.getVulnerabilityId(),
                finding.getFingerprint(),
                finding.getCreatedAt()
        );
    }
}

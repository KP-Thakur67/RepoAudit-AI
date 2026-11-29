package com.repoaudit.api.dto.response;

import com.repoaudit.shared.entity.Scan;
import com.repoaudit.shared.enums.ScanStatus;

import java.time.Instant;
import java.util.UUID;

public record ScanResponse(
        UUID scanId,
        String repositoryUrl,
        ScanStatus status,
        Instant createdAt,
        Instant startedAt,
        Instant completedAt,
        String errorMessage
) {

    public static ScanResponse fromEntity(
            Scan scan,
            String repositoryUrl) {

        return new ScanResponse(
                scan.getId(),
                repositoryUrl,
                scan.getStatus(),
                scan.getCreatedAt(),
                scan.getStartedAt(),
                scan.getCompletedAt(),
                scan.getErrorMessage()
        );
    }
}
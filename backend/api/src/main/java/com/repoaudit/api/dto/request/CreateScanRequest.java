package com.repoaudit.api.dto.request;

import jakarta.validation.constraints.NotBlank;

public record CreateScanRequest(
        @NotBlank(message = "repositoryUrl is required")
        String repositoryUrl
) {}
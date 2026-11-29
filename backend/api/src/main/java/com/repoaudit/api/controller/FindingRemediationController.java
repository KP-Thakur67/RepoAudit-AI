package com.repoaudit.api.controller;

import com.repoaudit.api.ai.remediation.RemediationRateLimiter;
import com.repoaudit.api.ai.remediation.RemediationService;
import com.repoaudit.api.dto.remediation.RemediationRequest;
import com.repoaudit.api.dto.remediation.RemediationResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/findings")
public class FindingRemediationController {
    private final RemediationService remediationService;

    public FindingRemediationController(RemediationService remediationService) {
        this.remediationService = remediationService;
    }

    @PostMapping("/{findingId}/remediation")
    public ResponseEntity<RemediationResponse> generate(
            @PathVariable String findingId,
            @Valid @RequestBody RemediationRequest request,
            HttpServletRequest servletRequest
    ) {
        String clientKey = servletRequest.getRemoteAddr();
        return ResponseEntity.ok(remediationService.generate(findingId, clientKey, request.shouldRegenerate()));
    }
}


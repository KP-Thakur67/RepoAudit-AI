package com.repoaudit.api.service;

import com.repoaudit.api.dto.FindingResponseDto;
import com.repoaudit.api.dto.request.CreateScanRequest;
import com.repoaudit.api.dto.response.ScanResponse;
import com.repoaudit.shared.enums.FindingCategory;
import com.repoaudit.shared.enums.Severity;

import java.util.List;
import java.util.UUID;

public interface ScanService {

    ScanResponse createScan(CreateScanRequest request);

    ScanResponse getScan(UUID scanId);

    List<FindingResponseDto> getFindings(
            UUID scanId,
            Severity severity,
            FindingCategory category,
            String scanner
    );
}
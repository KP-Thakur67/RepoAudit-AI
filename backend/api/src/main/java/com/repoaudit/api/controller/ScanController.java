package com.repoaudit.api.controller;

import com.repoaudit.api.dto.request.CreateScanRequest;
import com.repoaudit.api.dto.FindingResponseDto;
import com.repoaudit.api.dto.response.ScanResponse;
import com.repoaudit.api.dto.response.ScanReport;
import com.repoaudit.api.service.HealthScoreService;
import com.repoaudit.api.service.ScanService;
import com.repoaudit.shared.enums.FindingCategory;
import com.repoaudit.shared.enums.Severity;
import com.repoaudit.shared.enums.Severity;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/scans")
public class ScanController {

    private final ScanService scanService;
    private final HealthScoreService healthScoreService;

    @org.springframework.beans.factory.annotation.Autowired
    public ScanController(ScanService scanService, HealthScoreService healthScoreService) {
        this.scanService = scanService;
        this.healthScoreService = healthScoreService;
    }

    public ScanController(ScanService scanService) {
        this(scanService, null);
    }

    @io.swagger.v3.oas.annotations.Operation(summary = "Get scan health score and report", description = "Returns weighted health scores, finding totals, and scanner coverage for a scan.")
    @GetMapping("/{scanId}/report")
    public ResponseEntity<ScanReport> getReport(@PathVariable UUID scanId) {
        return ResponseEntity.ok(healthScoreService.report(scanId));
    }

    @PostMapping
    public ResponseEntity<ScanResponse> createScan(@Valid @RequestBody CreateScanRequest request) {
        ScanResponse response = scanService.createScan(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/{scanId}")
    public ResponseEntity<ScanResponse> getScan(@PathVariable UUID scanId) {
        ScanResponse response = scanService.getScan(scanId);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/{scanId}/findings")
    public ResponseEntity<List<FindingResponseDto>> getFindings(
            @PathVariable UUID scanId,
            @RequestParam(required = false) Severity severity,
            @RequestParam(required = false) FindingCategory category,
            @RequestParam(required = false) String scanner) {
        List<FindingResponseDto> findings = scanService.getFindings(scanId, severity, category, scanner);
        return ResponseEntity.ok(findings);
    }
}

package com.repoaudit.api.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.repoaudit.api.dto.FindingResponseDto;
import com.repoaudit.api.dto.request.CreateScanRequest;
import com.repoaudit.api.dto.response.ScanResponse;
import com.repoaudit.api.dto.response.ScanReport;
import com.repoaudit.api.service.HealthScoreService;
import com.repoaudit.api.exception.GlobalExceptionHandler;
import com.repoaudit.api.exception.ScanNotFoundException;
import com.repoaudit.api.service.ScanService;
import com.repoaudit.shared.enums.FindingCategory;
import com.repoaudit.shared.enums.ScanStatus;
import com.repoaudit.shared.enums.Severity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ScanControllerTest {

    private MockMvc mockMvc;
    private ObjectMapper objectMapper;

    @Mock
    private ScanService scanService;
    @Mock
    private HealthScoreService healthScoreService;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);

        objectMapper = new ObjectMapper();

        ScanController scanController =
                new ScanController(scanService, healthScoreService);

        mockMvc = MockMvcBuilders
                .standaloneSetup(scanController)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    @DisplayName("GET /api/scans/{scanId}/report returns report")
    void testGetReport() throws Exception {
        UUID id = UUID.randomUUID();
        ScanReport report = new ScanReport(null, java.util.Map.of(), 0, java.util.Map.of(), java.util.Map.of(),
                null, List.of(), ScanStatus.RUNNING);
        when(healthScoreService.report(id)).thenReturn(report);
        mockMvc.perform(get("/api/scans/{scanId}/report", id))
                .andExpect(status().isOk()).andExpect(jsonPath("$.scanStatus").value("RUNNING"))
                .andExpect(jsonPath("$.overallScore").doesNotExist());
    }

    @Test
    @DisplayName("POST /api/scans creates scan successfully")
    void testCreateScanSuccess() throws Exception {

        UUID scanId = UUID.randomUUID();

        CreateScanRequest request =
                new CreateScanRequest(
                        "https://github.com/spring-projects/spring-boot"
                );

        ScanResponse response =
                new ScanResponse(
                        scanId,
                        "https://github.com/spring-projects/spring-boot",
                        ScanStatus.QUEUED,
                        Instant.now(),
                        null,
                        null,
                        null
                );

        when(scanService.createScan(any(CreateScanRequest.class)))
                .thenReturn(response);

        mockMvc.perform(
                        post("/api/scans")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        objectMapper.writeValueAsString(request)
                                )
                )
                .andExpect(status().isCreated())
                .andExpect(
                        jsonPath("$.scanId")
                                .value(scanId.toString())
                )
                .andExpect(
                        jsonPath("$.status")
                                .value("QUEUED")
                );
    }

    @Test
    @DisplayName("GET /api/scans/{scanId} returns scan")
    void testGetScanSuccess() throws Exception {

        UUID scanId = UUID.randomUUID();

        ScanResponse response =
                new ScanResponse(
                        scanId,
                        "https://github.com/spring-projects/spring-boot",
                        ScanStatus.COMPLETED,
                        Instant.now(),
                        Instant.now(),
                        Instant.now(),
                        null
                );

        when(scanService.getScan(scanId))
                .thenReturn(response);

        mockMvc.perform(
                        get("/api/scans/{scanId}", scanId)
                )
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath("$.scanId")
                                .value(scanId.toString())
                )
                .andExpect(
                        jsonPath("$.status")
                                .value("COMPLETED")
                );
    }

    @Test
    @DisplayName("GET /api/scans/{scanId}/findings returns findings list")
    void testGetFindingsSuccess() throws Exception {

        UUID scanId = UUID.randomUUID();

        FindingResponseDto finding =
                new FindingResponseDto(
                        UUID.randomUUID(),
                        scanId,
                        "Gitleaks",
                        FindingCategory.SECURITY,
                        Severity.HIGH,
                        "generic-api-key",
                        "Hardcoded Secret",
                        "Secret detected",
                        "application.properties",
                        10,
                        10,
                        null,
                        null,
                        null,
                        null,
                        "fingerprint-123",
                        LocalDateTime.now()
                );

        when(
                scanService.getFindings(
                        eq(scanId),
                        any(),
                        any(),
                        any()
                )
        ).thenReturn(List.of(finding));

        mockMvc.perform(
                        get(
                                "/api/scans/{scanId}/findings",
                                scanId
                        )
                )
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath("$[0].scanner")
                                .value("Gitleaks")
                )
                .andExpect(
                        jsonPath("$[0].severity")
                                .value("HIGH")
                )
                .andExpect(
                        jsonPath("$[0].ruleId")
                                .value("generic-api-key")
                );
    }

    @Test
    @DisplayName("GET /api/scans/{scanId}/findings with nonexistent scan returns 404")
    void testGetFindingsNotFound() throws Exception {

        UUID scanId = UUID.randomUUID();

        when(
                scanService.getFindings(
                        eq(scanId),
                        any(),
                        any(),
                        any()
                )
        ).thenThrow(
                new ScanNotFoundException("Scan not found")
        );

        mockMvc.perform(
                        get(
                                "/api/scans/{scanId}/findings",
                                scanId
                        )
                )
                .andExpect(status().isNotFound());
    }
}

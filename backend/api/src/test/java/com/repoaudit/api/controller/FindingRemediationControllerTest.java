package com.repoaudit.api.controller;

import com.repoaudit.api.dto.remediation.RemediationResponse;
import com.repoaudit.api.exception.GlobalExceptionHandler;
import com.repoaudit.api.exception.ResourceNotFoundException;
import com.repoaudit.api.ai.remediation.RemediationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class FindingRemediationControllerTest {
    private RemediationService service;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        service = mock(RemediationService.class);
        mockMvc = MockMvcBuilders.standaloneSetup(new FindingRemediationController(service))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void rejectsMalformedFindingId() throws Exception {
        doThrow(new IllegalArgumentException("Invalid finding ID."))
                .when(service).generate(eq("not-a-uuid"), anyString(), anyBoolean());
        mockMvc.perform(post("/api/findings/not-a-uuid/remediation")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"regenerate\":false}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void returnsRemediationAndRegenerateFlag() throws Exception {
        UUID id = UUID.randomUUID();
        RemediationResponse response = new RemediationResponse(
                "Summary", "Cause", "Risk", "Fix", List.of("Step"),
                null, "safe code", null, null, List.of("Verify"), List.of(), 0.75, false
        );
        when(service.generate(eq(id.toString()), anyString(), anyBoolean())).thenReturn(response);

        mockMvc.perform(post("/api/findings/{findingId}/remediation", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"regenerate\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary").value("Summary"))
                .andExpect(jsonPath("$.codeBefore").doesNotExist())
                .andExpect(jsonPath("$.codeAfter").value("safe code"));

        verify(service).generate(eq(id.toString()), anyString(), eq(true));
    }

    @Test
    void returnsNotFoundForUnknownFinding() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.generate(eq(id.toString()), anyString(), anyBoolean()))
                .thenThrow(new ResourceNotFoundException("Finding not found."));

        mockMvc.perform(post("/api/findings/{findingId}/remediation", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"regenerate\":false}"))
                .andExpect(status().isNotFound());
    }
}

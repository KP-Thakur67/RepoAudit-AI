package com.repoaudit.api.ai.remediation;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.repoaudit.api.dto.remediation.RemediationResponse;
import com.repoaudit.api.exception.RemediationServiceException;
import com.repoaudit.shared.entity.Finding;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class GeminiRemediationClientTest {
    private ObjectMapper mapper;
    private RestClient.Builder builder;
    private MockRestServiceServer server;
    private GeminiProperties properties;

    @BeforeEach
    void setUp() {
        mapper = new ObjectMapper();
        builder = RestClient.builder().baseUrl("https://generativelanguage.googleapis.com");
        server = MockRestServiceServer.bindTo(builder).build();
        properties = new GeminiProperties("test-key", "gemini-test", "https://generativelanguage.googleapis.com", Duration.ofSeconds(2), Duration.ofSeconds(90));
    }

    @Test
    void parsesStructuredProviderResponseWithoutBeforeCode() throws Exception {
        server.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-test:generateContent"))
                .andExpect(header("x-goog-api-key", "test-key"))
                .andExpect(content().string(containsString("\"responseMimeType\":\"application/json\"")))
                .andExpect(content().string(containsString("\"maxOutputTokens\":2048")))
                .andRespond(withSuccess(providerResponse(validJson()), MediaType.APPLICATION_JSON));

        RemediationResponse result = client().generate(finding());

        assertEquals("Use parameterized SQL.", result.summary());
        assertEquals(0.82, result.confidence());
        assertNull(result.codeBefore());
        server.verify();
    }

    @Test
    void mapsProviderTimeoutToGatewayTimeout() throws Exception {
        server.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-test:generateContent"))
                .andRespond(withException(new IOException(new SocketTimeoutException("timeout"))));

        RemediationServiceException error = assertThrows(RemediationServiceException.class, () -> client().generate(finding()));

        assertEquals(504, error.getStatus().value());
        server.verify();
    }

    @Test
    void mapsProviderFailureToBadGateway() {
        server.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-test:generateContent"))
                .andRespond(withServerError());

        RemediationServiceException error = assertThrows(RemediationServiceException.class, () -> client().generate(finding()));

        assertEquals(502, error.getStatus().value());
        server.verify();
    }

    @Test
    void mapsProviderAuthenticationFailureToUsefulSanitizedMessage() {
        server.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-test:generateContent"))
                .andRespond(org.springframework.test.web.client.response.MockRestResponseCreators.withStatus(org.springframework.http.HttpStatus.UNAUTHORIZED)
                        .body("{\"error\":{\"message\":\"API key not valid\"}}")
                        .contentType(MediaType.APPLICATION_JSON));

        RemediationServiceException error = assertThrows(RemediationServiceException.class, () -> client().generate(finding()));

        assertEquals(502, error.getStatus().value());
        org.junit.jupiter.api.Assertions.assertTrue(error.getMessage().contains("credentials"));
        server.verify();
    }

    @Test
    void mapsProviderRateLimitToServiceUnavailable() {
        server.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-test:generateContent"))
                .andRespond(org.springframework.test.web.client.response.MockRestResponseCreators.withStatus(org.springframework.http.HttpStatus.TOO_MANY_REQUESTS)
                        .body("quota exceeded")
                        .contentType(MediaType.TEXT_PLAIN));

        RemediationServiceException error = assertThrows(RemediationServiceException.class, () -> client().generate(finding()));

        assertEquals(503, error.getStatus().value());
        org.junit.jupiter.api.Assertions.assertTrue(error.getMessage().contains("quota"));
        server.verify();
    }

    @Test
    void rejectsMalformedProviderJson() throws Exception {
        server.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-test:generateContent"))
                .andRespond(withSuccess(providerResponse("{not-json"), MediaType.APPLICATION_JSON));

        RemediationServiceException error = assertThrows(RemediationServiceException.class, () -> client().generate(finding()));

        assertEquals(502, error.getStatus().value());
        server.verify();
    }

    @Test
    void rejectsIncompleteProviderResponse() throws Exception {
        server.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-test:generateContent"))
                .andRespond(withSuccess(providerResponse("{\"summary\":\"Missing required fields\"}"), MediaType.APPLICATION_JSON));

        RemediationServiceException error = assertThrows(RemediationServiceException.class, () -> client().generate(finding()));

        assertEquals(502, error.getStatus().value());
        server.verify();
    }

    private GeminiRemediationClient client() {
        return new GeminiRemediationClient(builder.build(), properties, mapper);
    }

    private Finding finding() {
        Finding finding = new Finding();
        finding.setTitle("SQL query construction");
        finding.setMessage("Query uses string concatenation.");
        finding.setScanner("Semgrep");
        finding.setRuleId("java.sql.injection");
        return finding;
    }

    private String validJson() {
        return """
                {
                  "summary":"Use parameterized SQL.",
                  "rootCause":"Input is concatenated into a query.",
                  "riskExplanation":"Untrusted input can alter query structure.",
                  "recommendedFix":"Bind user input as a query parameter.",
                  "stepByStepInstructions":["Create a prepared statement","Bind the input value"],
                  "codeAfter":null,
                  "dependencyUpgrade":null,
                  "verificationSteps":["Run the relevant tests"],
                  "warnings":[],
                  "confidence":0.82
                }
                """;
    }

    private String providerResponse(String generatedJson) throws Exception {
        return mapper.writeValueAsString(Map.of(
                "candidates", List.of(Map.of("content", Map.of("parts", List.of(Map.of("text", generatedJson)))))
        ));
    }
}

package com.repoaudit.api.ai.remediation;

import com.repoaudit.api.dto.remediation.DependencyUpgrade;
import com.repoaudit.api.dto.remediation.RemediationResponse;
import com.repoaudit.api.exception.RemediationServiceException;
import com.repoaudit.api.exception.ResourceNotFoundException;
import com.repoaudit.shared.entity.Finding;
import com.repoaudit.shared.enums.FindingCategory;
import com.repoaudit.shared.enums.Severity;
import com.repoaudit.shared.repository.FindingRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RemediationServiceTest {
    private FindingRepository findingRepository;
    private RemediationGenerator generator;
    private Finding finding;
    private RemediationService service;

    @BeforeEach
    void setUp() {
        findingRepository = mock(FindingRepository.class);
        generator = mock(RemediationGenerator.class);
        RemediationRateLimiter limiter = new RemediationRateLimiter(5, 60);
        service = new RemediationService(
                findingRepository,
                generator,
                new GeminiProperties("configured", "gemini-test", "https://example.invalid", Duration.ofSeconds(1), Duration.ofSeconds(30)),
                limiter
        );
        finding = new Finding();
        finding.setId(UUID.randomUUID());
        finding.setFingerprint("finding-fingerprint");
        finding.setTitle("Unsafe dependency");
        finding.setMessage("Vulnerable package version");
        finding.setScanner("OSV-Scanner");
        finding.setCategory(FindingCategory.DEPENDENCY);
        finding.setSeverity(Severity.HIGH);
        finding.setDependencyName("org.example:sample");
        finding.setDependencyVersion("1.0.0");
        finding.setFixedVersion("1.2.3");
        finding.setFilePath("pom.xml");
        when(findingRepository.findById(finding.getId())).thenReturn(Optional.of(finding));
    }

    @Test
    void returnsGeneratedSuggestionAndUsesScannerFixedVersion() {
        when(generator.generate(finding)).thenReturn(response(new DependencyUpgrade(
                "invented:package", "0.0.1", "99.0.0", "pom.xml", "wrong change", "Check compatibility."
        ), null));

        RemediationResponse result = service.generate(finding.getId().toString(), "127.0.0.1", false);

        assertEquals("1.2.3", result.fixedVersion());
        assertEquals("org.example:sample", result.dependencyUpgrade().packageName());
        assertEquals("1.0.0", result.dependencyUpgrade().currentVersion());
        assertEquals("1.2.3", result.dependencyUpgrade().fixedVersion());
        assertTrue(result.dependencyUpgrade().change().contains("<version>1.2.3</version>"));
        assertNull(result.codeBefore());
        verify(generator).generate(finding);
    }

    @Test
    void cachesByFindingContextAndRegeneratesOnlyWhenRequested() {
        when(generator.generate(finding)).thenReturn(response(null, "safe replacement"))
                .thenReturn(response(null, "new safe replacement"));

        RemediationResponse first = service.generate(finding.getId().toString(), "127.0.0.1", false);
        RemediationResponse cached = service.generate(finding.getId().toString(), "127.0.0.1", false);
        RemediationResponse regenerated = service.generate(finding.getId().toString(), "127.0.0.1", true);

        assertFalse(first.cached());
        assertTrue(cached.cached());
        assertEquals("safe replacement", cached.codeAfter());
        assertEquals("new safe replacement", regenerated.codeAfter());
        verify(generator, org.mockito.Mockito.times(2)).generate(finding);
    }

    @Test
    void rejectsUnknownFindingId() {
        assertThrows(ResourceNotFoundException.class, () -> service.generate(UUID.randomUUID().toString(), "127.0.0.1", false));
        verify(generator, never()).generate(finding);
    }

    @Test
    void rejectsMalformedFindingId() {
        assertThrows(IllegalArgumentException.class, () -> service.generate("not-a-uuid", "127.0.0.1", false));
        verify(generator, never()).generate(finding);
    }

    @Test
    void reportsMissingApiKeyWithoutCallingProvider() {
        RemediationService unavailable = new RemediationService(
                findingRepository,
                generator,
                new GeminiProperties("", "gemini-test", "https://example.invalid", Duration.ofSeconds(1), Duration.ofSeconds(30)),
                new RemediationRateLimiter(5, 60)
        );

        RemediationServiceException error = assertThrows(
                RemediationServiceException.class,
                () -> unavailable.generate(finding.getId().toString(), "127.0.0.1", false)
        );

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, error.getStatus());
        verify(generator, never()).generate(finding);
    }

    @Test
    void includesCodeSuggestionWithoutInventingBeforeCode() {
        when(generator.generate(finding)).thenReturn(response(null, "corrected code"));

        RemediationResponse result = service.generate(finding.getId().toString(), "127.0.0.1", false);

        assertNull(result.codeBefore());
        assertEquals("corrected code", result.codeAfter());
        assertTrue(result.warnings().stream().anyMatch(value -> value.contains("without a verified source snippet")));
    }

    @Test
    void doesNotInventAnUpgradeWhenScannerHasNoFixedVersion() {
        finding.setFixedVersion(null);
        when(generator.generate(finding)).thenReturn(response(
                new DependencyUpgrade("org.example:sample", "1.0.0", "99.0.0", "pom.xml", "unsafe", "notes"),
                null
        ));

        RemediationResponse result = service.generate(finding.getId().toString(), "127.0.0.1", false);

        assertNull(result.fixedVersion());
        assertNull(result.dependencyUpgrade());
    }

    private RemediationResponse response(DependencyUpgrade dependency, String codeAfter) {
        return new RemediationResponse(
                "Summary",
                "Root cause",
                "Risk explanation",
                "Recommended fix",
                List.of("Review the change"),
                "model must not provide a before state",
                codeAfter,
                dependency,
                "model fixed version",
                List.of("Run tests"),
                List.of(),
                0.8,
                false
        );
    }
}

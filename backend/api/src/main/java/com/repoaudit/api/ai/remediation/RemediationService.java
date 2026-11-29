package com.repoaudit.api.ai.remediation;

import com.repoaudit.api.dto.remediation.DependencyUpgrade;
import com.repoaudit.api.dto.remediation.RemediationResponse;
import com.repoaudit.api.exception.RemediationServiceException;
import com.repoaudit.api.exception.ResourceNotFoundException;
import com.repoaudit.shared.entity.Finding;
import com.repoaudit.shared.repository.FindingRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class RemediationService {
    private static final long CACHE_TTL_MILLIS = 12 * 60 * 60 * 1000L;
    private static final int CACHE_LIMIT = 1000;
    private final FindingRepository findingRepository;
    private final RemediationGenerator generator;
    private final GeminiProperties properties;
    private final RemediationRateLimiter rateLimiter;
    private final Map<String, CacheEntry> cache = new ConcurrentHashMap<>();

    public RemediationService(
            FindingRepository findingRepository,
            RemediationGenerator generator,
            GeminiProperties properties,
            RemediationRateLimiter rateLimiter
    ) {
        this.findingRepository = findingRepository;
        this.generator = generator;
        this.properties = properties;
        this.rateLimiter = rateLimiter;
    }

    public RemediationResponse generate(String findingId, String clientKey, boolean regenerate) {
        Finding finding;
        try {
            finding = findingRepository.findById(java.util.UUID.fromString(findingId))
                    .orElseThrow(() -> new ResourceNotFoundException("Finding not found."));
        } catch (IllegalArgumentException exception) {
            throw exception;
        }
        if (properties.apiKey() == null || properties.apiKey().isBlank()) {
            throw new RemediationServiceException("AI remediation is not configured on this server.", HttpStatus.SERVICE_UNAVAILABLE);
        }
        rateLimiter.check(clientKey);
        String cacheKey = cacheKey(finding);
        long now = System.currentTimeMillis();
        CacheEntry cached = cache.get(cacheKey);
        if (!regenerate && cached != null && cached.expiresAt() > now) {
            return cached.response().withCached(true);
        }
        RemediationResponse generated = generator.generate(finding);
        RemediationResponse safe = enforceFindingFacts(generated, finding);
        if (cache.size() >= CACHE_LIMIT) {
            cache.entrySet().removeIf(entry -> entry.getValue().expiresAt() <= now);
            if (cache.size() >= CACHE_LIMIT) cache.clear();
        }
        cache.put(cacheKey, new CacheEntry(safe.withCached(false), now + CACHE_TTL_MILLIS));
        return safe;
    }

    private RemediationResponse enforceFindingFacts(RemediationResponse response, Finding finding) {
        if (response == null) {
            throw new RemediationServiceException("The remediation provider returned an invalid response.", HttpStatus.BAD_GATEWAY);
        }
        String fixedVersion = trim(finding.getFixedVersion());
        DependencyUpgrade dependencyUpgrade = fixedVersion == null
                ? null
                : dependencyUpgrade(finding, fixedVersion, response.dependencyUpgrade());
        List<String> warnings = response.warnings() == null ? List.of() : response.warnings();
        if (response.codeAfter() != null && !response.codeAfter().isBlank()
                && warnings.stream().noneMatch(value -> value.toLowerCase().contains("verified source"))) {
            warnings = append(warnings, "Suggested code was generated without a verified source snippet. Review it against the current file before applying it.");
        }
        return new RemediationResponse(
                sanitize(response.summary(), 3000),
                sanitize(response.rootCause(), 5000),
                sanitize(response.riskExplanation(), 5000),
                sanitize(response.recommendedFix(), 5000),
                sanitizeList(response.stepByStepInstructions()),
                null,
                sanitize(response.codeAfter(), 16000),
                dependencyUpgrade,
                fixedVersion,
                sanitizeList(response.verificationSteps()),
                sanitizeList(warnings),
                response.confidence(),
                false
        );
    }

    private DependencyUpgrade dependencyUpgrade(Finding finding, String fixedVersion, DependencyUpgrade generated) {
        String packageName = trim(finding.getDependencyName());
        String currentVersion = trim(finding.getDependencyVersion());
        String packageFile = trim(finding.getFilePath());
        if (packageName == null) {
            packageName = generated == null ? null : trim(generated.packageName());
        }
        if (packageName == null) {
            return new DependencyUpgrade(null, currentVersion, fixedVersion, packageFile, null,
                    "Confirm the package coordinates and check compatibility before applying the scanner-provided fixed version.");
        }
        String change = dependencyChange(packageName, currentVersion, fixedVersion, packageFile);
        String compatibility = generated == null ? null : sanitize(generated.compatibilityNotes(), 2000);
        if (compatibility == null) {
            compatibility = "Use only the scanner-reported fixed version. Check your framework and runtime compatibility, then run the project's dependency and test checks.";
        }
        return new DependencyUpgrade(packageName, currentVersion, fixedVersion, packageFile, change, compatibility);
    }

    private String dependencyChange(String name, String currentVersion, String version, String path) {
        String file = path == null ? "" : path.toLowerCase();
        if (file.endsWith("pom.xml") && name.contains(":")) {
            String[] coordinates = name.split(":", 2);
            return "<dependency>\n  <groupId>" + xml(coordinates[0]) + "</groupId>\n  <artifactId>" + xml(coordinates[1]) + "</artifactId>\n  <version>" + xml(version) + "</version>\n</dependency>";
        }
        if ((file.endsWith("build.gradle") || file.endsWith("build.gradle.kts")) && name.contains(":")) {
            String coordinates = name + ":" + version;
            return file.endsWith(".kts")
                    ? "implementation(\"" + coordinates + "\")"
                    : "implementation '" + coordinates + "'";
        }
        if (file.endsWith("package.json")) {
            return "\"" + json(name) + "\": \"" + json(version) + "\"";
        }
        if (file.endsWith("pnpm-lock.yaml")) {
            return "pnpm add " + name + "@" + version;
        }
        if (file.endsWith("yarn.lock")) {
            return "yarn add " + name + "@" + version;
        }
        if (file.endsWith("package-lock.json") || file.endsWith("npm-shrinkwrap.json")) {
            return "npm install " + name + "@" + version;
        }
        return "Update " + name + " from " + (currentVersion == null ? "the installed version" : currentVersion) + " to " + version + " in the relevant dependency manifest.";
    }

    private String cacheKey(Finding finding) {
        String context = String.join("\u001f",
                value(finding.getFingerprint()),
                value(finding.getTitle()),
                value(finding.getMessage()),
                value(finding.getSeverity()),
                value(finding.getCategory()),
                value(finding.getScanner()),
                value(finding.getRuleId()),
                value(finding.getVulnerabilityId()),
                value(finding.getFilePath()),
                value(finding.getDependencyName()),
                value(finding.getDependencyVersion()),
                value(finding.getFixedVersion()));
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(context.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception exception) {
            throw new IllegalStateException("Unable to calculate remediation cache key.", exception);
        }
    }

    private String sanitize(String value, int maximum) {
        String safe = SensitiveTextSanitizer.sanitize(value, maximum);
        return safe.isBlank() ? null : safe;
    }

    private List<String> sanitizeList(List<String> values) {
        if (values == null) return List.of();
        return values.stream().filter(value -> value != null && !value.isBlank()).limit(12)
                .map(value -> sanitize(value, 2000)).filter(value -> value != null).toList();
    }

    private List<String> append(List<String> values, String warning) {
        java.util.ArrayList<String> result = new java.util.ArrayList<>(values);
        result.add(warning);
        return List.copyOf(result);
    }

    private String trim(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private String value(Object value) {
        return value == null ? "" : value.toString();
    }

    private String xml(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&apos;");
    }

    private String json(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private record CacheEntry(RemediationResponse response, long expiresAt) {
    }
}

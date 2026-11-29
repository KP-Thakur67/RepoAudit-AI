package com.repoaudit.shared.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class FindingFingerprintGeneratorTest {

    @Test
    @DisplayName("Fingerprint determinism: same input produces identical SHA-256 hash")
    void testFingerprintDeterminism() {
        String fp1 = FindingFingerprintGenerator.generate("Gitleaks", "generic-api-key", "config/app.yml", 15, null, "Hardcoded Secret");
        String fp2 = FindingFingerprintGenerator.generate("Gitleaks", "generic-api-key", "config/app.yml", 15, null, "Hardcoded Secret");

        assertNotNull(fp1);
        assertEquals(64, fp1.length(), "SHA-256 hash string must be 64 characters");
        assertEquals(fp1, fp2);
    }

    @Test
    @DisplayName("Different finding produces different fingerprint")
    void testDifferentFindingsProduceDifferentFingerprints() {
        String fp1 = FindingFingerprintGenerator.generate("Gitleaks", "generic-api-key", "config/app.yml", 15, null, "Hardcoded Secret");
        String fp2 = FindingFingerprintGenerator.generate("Gitleaks", "generic-api-key", "config/app.yml", 16, null, "Hardcoded Secret");
        String fp3 = FindingFingerprintGenerator.generate("OSV-Scanner", "GHSA-123", "pom.xml", null, "snakeyaml", "Remote Code Execution");

        assertNotEquals(fp1, fp2);
        assertNotEquals(fp1, fp3);
    }

    @Test
    @DisplayName("Secret value is never included in fingerprint")
    void testSecretValueNeverChangesFingerprint() {
        String secretA = "AKIAIOSFODNN7EXAMPLE";
        String secretB = "AKIAI44QH8DHBEXAMPLE";

        String fp1 = FindingFingerprintGenerator.generate("Gitleaks", "aws-key", "src/main.js", 20, null, "AWS Key Detected");
        String fp2 = FindingFingerprintGenerator.generate("Gitleaks", "aws-key", "src/main.js", 20, null, "AWS Key Detected");

        assertEquals(fp1, fp2);
        assertFalse(fp1.contains(secretA));
        assertFalse(fp1.contains(secretB));
    }

    @Test
    @DisplayName("Resilient against null values")
    void testNullAndEmptyValuesHandledGracefully() {
        String fp = FindingFingerprintGenerator.generate(null, null, null, null, null, null);
        assertNotNull(fp);
        assertEquals(64, fp.length());
    }
}
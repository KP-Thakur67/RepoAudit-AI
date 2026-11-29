package com.repoaudit.shared.util;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

public final class FindingFingerprintGenerator {

    private FindingFingerprintGenerator() {}

    public static String generate(String scanner, String ruleOrVulnerabilityId, String filePath, Integer lineStart, String dependencyName, String messageOrTitle) {
        StringBuilder sb = new StringBuilder();
        sb.append(safe(scanner)).append(":");
        sb.append(safe(ruleOrVulnerabilityId)).append(":");
        sb.append(safe(filePath)).append(":");
        sb.append(lineStart != null ? lineStart : 0).append(":");
        sb.append(safe(dependencyName)).append(":");
        sb.append(safe(messageOrTitle));

        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(sb.toString().getBytes(StandardCharsets.UTF_8));
            StringBuilder hexString = new StringBuilder();
            for (byte b : hash) {
                String hex = Integer.toHexString(0xff & b);
                if (hex.length() == 1) {
                    hexString.append('0');
                }
                hexString.append(hex);
            }
            return hexString.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm not available", e);
        }
    }

    private static String safe(String val) {
        return val == null ? "" : val.trim().toLowerCase();
    }
}
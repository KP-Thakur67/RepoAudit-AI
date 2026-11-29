package com.repoaudit.worker.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConfigurationProperties(prefix = "repoaudit.scanners")
public class ScannerProperties {

    private int parallelism = 4;

    private ScannerConfig gitleaks =
            new ScannerConfig(
                    true,
                    "zricethezav/gitleaks:v8.18.4",
                    120L
            );

    private ScannerConfig osv =
            new ScannerConfig(
                    true,
                    "ghcr.io/google/osv-scanner:v1.9.2",
                    180L
            );

    private ScannerConfig semgrep =
            new ScannerConfig(
                    true,
                    "semgrep/semgrep:1.176.1",
                    180L
            );

    private ScannerConfig eslint =
            new ScannerConfig(
                    true,
                    "node:22.19.0-alpine",
                    180L
            );

    private ScannerConfig spotbugs =
            new ScannerConfig(
                    true,
                    "spotbugs/spotbugs:4.10.3",
                    180L
            );

    private ScannerConfig pmd =
            new ScannerConfig(
                    true,
                    "pmdcode/pmd:7.26.0",
                    180L
            );

    private ScannerConfig ruff =
            new ScannerConfig(
                    true,
                    "ghcr.io/astral-sh/ruff:0.16.3",
                    120L
            );

    public int getParallelism() {
        return parallelism;
    }

    public void setParallelism(int parallelism) {
        this.parallelism = parallelism;
    }

    public ScannerConfig getGitleaks() {
        return gitleaks;
    }

    public void setGitleaks(ScannerConfig gitleaks) {
        this.gitleaks = gitleaks;
    }

    public ScannerConfig getOsv() {
        return osv;
    }

    public void setOsv(ScannerConfig osv) {
        this.osv = osv;
    }

    public ScannerConfig getSemgrep() {
        return semgrep;
    }

    public void setSemgrep(ScannerConfig semgrep) {
        this.semgrep = semgrep;
    }

    public ScannerConfig getEslint() {
        return eslint;
    }

    public void setEslint(ScannerConfig eslint) {
        this.eslint = eslint;
    }

    public ScannerConfig getSpotbugs() {
        return spotbugs;
    }

    public void setSpotbugs(ScannerConfig spotbugs) {
        this.spotbugs = spotbugs;
    }

    public ScannerConfig getPmd() {
        return pmd;
    }

    public void setPmd(ScannerConfig pmd) {
        this.pmd = pmd;
    }

    public ScannerConfig getRuff() {
        return ruff;
    }

    public void setRuff(ScannerConfig ruff) {
        this.ruff = ruff;
    }

    public static class ScannerConfig {

        private boolean enabled = true;

        private String image;

        private long timeoutSeconds = 120L;

        public ScannerConfig() {
        }

        public ScannerConfig(
                boolean enabled,
                String image,
                long timeoutSeconds) {

            this.enabled = enabled;
            this.image = image;
            this.timeoutSeconds = timeoutSeconds;
        }

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public String getImage() {
            return image;
        }

        public void setImage(String image) {
            this.image = image;
        }

        public long getTimeoutSeconds() {
            return timeoutSeconds;
        }

        public void setTimeoutSeconds(long timeoutSeconds) {
            this.timeoutSeconds = timeoutSeconds;
        }
    }
}
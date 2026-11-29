package com.repoaudit.worker.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConfigurationProperties(prefix = "repoaudit.sandbox")
public class SandboxProperties {

    private String image = "alpine/git:latest";
    private String memoryLimit = "512m";
    private String cpuLimit = "1.0";
    private int pidsLimit = 100;
    private long timeoutSeconds = 120L;
    private String user = "";
    private String baseDir = "";
    private String hostBaseDir = "";

    public String getImage() {
        return image;
    }

    public void setImage(String image) {
        this.image = image;
    }

    public String getMemoryLimit() {
        return memoryLimit;
    }

    public void setMemoryLimit(String memoryLimit) {
        this.memoryLimit = memoryLimit;
    }

    public String getCpuLimit() {
        return cpuLimit;
    }

    public void setCpuLimit(String cpuLimit) {
        this.cpuLimit = cpuLimit;
    }

    public int getPidsLimit() {
        return pidsLimit;
    }

    public void setPidsLimit(int pidsLimit) {
        this.pidsLimit = pidsLimit;
    }

    public long getTimeoutSeconds() {
        return timeoutSeconds;
    }

    public void setTimeoutSeconds(long timeoutSeconds) {
        this.timeoutSeconds = timeoutSeconds;
    }

    public String getUser() {
        return user;
    }

    public void setUser(String user) {
        this.user = user;
    }

    public String getBaseDir() {
        return baseDir;
    }

    public void setBaseDir(String baseDir) {
        this.baseDir = baseDir;
    }

    /**
     * The REAL absolute path on the Docker host machine that corresponds to
     * {@link #baseDir} inside this (worker) container. This is required because
     * the worker talks to the host's Docker daemon via the mounted docker.sock
     * (Docker-outside-of-Docker). Any "-v" bind mount source used in a
     * "docker run" command issued by the worker is resolved by the HOST daemon
     * against the HOST filesystem, not the worker container's filesystem.
     * If this is left empty, it falls back to {@link #baseDir}, which reproduces
     * the historical (buggy) behavior.
     */
    public String getHostBaseDir() {
        return hostBaseDir;
    }

    public void setHostBaseDir(String hostBaseDir) {
        this.hostBaseDir = hostBaseDir;
    }
}
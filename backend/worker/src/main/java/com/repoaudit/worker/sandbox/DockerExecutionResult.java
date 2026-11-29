package com.repoaudit.worker.sandbox;

public record DockerExecutionResult(int exitCode, String stdout, String stderr) {

    public boolean isSuccess() {
        return exitCode == 0;
    }
}
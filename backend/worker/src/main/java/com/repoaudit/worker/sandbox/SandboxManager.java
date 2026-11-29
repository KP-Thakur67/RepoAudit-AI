package com.repoaudit.worker.sandbox;

import java.util.List;

public interface SandboxManager {

    SandboxWorkspace createWorkspace(String scanId);

    void cleanupWorkspace(SandboxWorkspace workspace);

    DockerExecutionResult runInSandbox(
            SandboxWorkspace workspace,
            String image,
            List<String> commandArgs,
            boolean enableNetwork,
            long timeoutSeconds
    );

    boolean isAvailable();
}
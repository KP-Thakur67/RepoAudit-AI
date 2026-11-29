package com.repoaudit.worker.sandbox;

import java.util.List;

public interface DockerExecutor {

    DockerExecutionResult execute(List<String> command, long timeoutSeconds);

    boolean isDockerAvailable();
}
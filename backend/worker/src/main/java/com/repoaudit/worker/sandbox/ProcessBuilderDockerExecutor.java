package com.repoaudit.worker.sandbox;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

@Component
public class ProcessBuilderDockerExecutor implements DockerExecutor {

    private static final Logger log = LoggerFactory.getLogger(ProcessBuilderDockerExecutor.class);

    @Override
    public DockerExecutionResult execute(List<String> command, long timeoutSeconds) {
        log.debug("Executing Docker command: {}", String.join(" ", command));
        try {
            ProcessBuilder processBuilder = new ProcessBuilder(command);
            processBuilder.redirectErrorStream(false);

            Process process = processBuilder.start();

            CompletableFuture<String> stdoutFuture = CompletableFuture.supplyAsync(() -> readStream(process.getInputStream()));
            CompletableFuture<String> stderrFuture = CompletableFuture.supplyAsync(() -> readStream(process.getErrorStream()));

            boolean finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                throw new SandboxException("Docker command timed out after " + timeoutSeconds + " seconds: " + String.join(" ", command));
            }

            int exitCode = process.exitValue();
            String stdout = stdoutFuture.get(5, TimeUnit.SECONDS);
            String stderr = stderrFuture.get(5, TimeUnit.SECONDS);

            return new DockerExecutionResult(exitCode, stdout, stderr);
        } catch (SandboxException e) {
            throw e;
        } catch (Exception e) {
            throw new SandboxException("Failed to execute Docker command: " + e.getMessage(), e);
        }
    }

    @Override
    public boolean isDockerAvailable() {
        try {
            DockerExecutionResult result = execute(List.of("docker", "--version"), 5);
            return result.isSuccess();
        } catch (Exception e) {
            return false;
        }
    }

    private String readStream(InputStream inputStream) {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line).append(System.lineSeparator());
            }
            return sb.toString().trim();
        } catch (Exception e) {
            return "";
        }
    }
}
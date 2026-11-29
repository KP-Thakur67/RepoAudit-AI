package com.repoaudit.worker.sandbox;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProcessBuilderDockerExecutorTest {

    private final ProcessBuilderDockerExecutor executor = new ProcessBuilderDockerExecutor();

    @Test
    @DisplayName("Requirement 13: Timeout handling forcibly destroys process and throws SandboxException")
    void testCommandTimeoutHandling() {
        Path testClasses;
        try {
            testClasses = Path.of(SleepProcess.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        } catch (java.net.URISyntaxException exception) {
            throw new IllegalStateException(exception);
        }
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        List<String> hangCommand = List.of(java, "-cp", testClasses.toString(), SleepProcess.class.getName());

        SandboxException ex = assertThrows(SandboxException.class, () ->
                executor.execute(hangCommand, 1));

        assertTrue(ex.getMessage().contains("timed out after 1 seconds"));
    }

    @Test
    @DisplayName("Process execution returns standard output and exit code correctly")
    void testSuccessfulExecution() {
        boolean isWindows = System.getProperty("os.name").toLowerCase().contains("win");
        List<String> command = isWindows
                ? List.of("cmd.exe", "/c", "echo RepoAuditSandboxTest")
                : List.of("echo", "RepoAuditSandboxTest");

        DockerExecutionResult result = executor.execute(command, 5);

        assertNotNull(result);
        assertTrue(result.isSuccess());
        assertTrue(result.stdout().contains("RepoAuditSandboxTest"));
    }
}

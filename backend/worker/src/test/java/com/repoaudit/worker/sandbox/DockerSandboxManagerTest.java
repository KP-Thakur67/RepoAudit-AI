package com.repoaudit.worker.sandbox;

import com.repoaudit.worker.config.SandboxProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DockerSandboxManagerTest {

    private DockerExecutor dockerExecutor;
    private SandboxProperties sandboxProperties;
    private DockerSandboxManager sandboxManager;

    @BeforeEach
    void setUp(@TempDir Path tempSandboxRoot) {
        dockerExecutor = mock(DockerExecutor.class);
        sandboxProperties = new SandboxProperties();
        sandboxProperties.setBaseDir(tempSandboxRoot.toString());

        sandboxManager = new DockerSandboxManager(dockerExecutor, sandboxProperties);
    }

    @Test
    @DisplayName("Requirement 5 & 11: Docker sandbox creation under isolated root without arbitrary paths")
    void testDockerSandboxCreation() {
        String scanId = "74f725c7-89da-4fc0-99a8-9de7257ff5c6";
        SandboxWorkspace workspace = sandboxManager.createWorkspace(scanId);

        assertNotNull(workspace);
        assertNotNull(workspace.getHostPath());
        assertTrue(Files.exists(workspace.getHostPath()));
        assertTrue(Files.exists(workspace.getRepositoryPath()));

        assertTrue(workspace.getHostPath().startsWith(sandboxManager.getSandboxRootDirectory()));
        assertTrue(workspace.getContainerName().contains("74f725c7-89da-4fc0-99a8-9de7257ff5c6"));
    }

    @Test
    @DisplayName("Requirement 6: Docker sandbox cleanup removes directory and terminates container")
    void testDockerSandboxCleanup() throws IOException {
        when(dockerExecutor.execute(anyList(), anyLong()))
                .thenReturn(new DockerExecutionResult(0, "container removed", ""));

        SandboxWorkspace workspace = sandboxManager.createWorkspace("test-scan-cleanup");
        Path hostPath = workspace.getHostPath();
        assertTrue(Files.exists(hostPath));

        Files.writeString(workspace.getRepositoryPath().resolve("test.txt"), "sample file");

        sandboxManager.cleanupWorkspace(workspace);

        assertFalse(Files.exists(hostPath), "Workspace directory must be deleted");
        verify(dockerExecutor).execute(List.of("docker", "rm", "-f", workspace.getContainerName()), 10L);
    }

    @Test
    @DisplayName("Requirement 7: Failure cleanup ensures resources are removed")
    void testFailureCleanup() {
        when(dockerExecutor.execute(anyList(), anyLong()))
                .thenReturn(new DockerExecutionResult(1, "", "no such container"));

        SandboxWorkspace workspace = sandboxManager.createWorkspace("test-failure-cleanup");
        Path hostPath = workspace.getHostPath();

        sandboxManager.cleanupWorkspace(workspace);

        assertFalse(Files.exists(hostPath));
    }
}
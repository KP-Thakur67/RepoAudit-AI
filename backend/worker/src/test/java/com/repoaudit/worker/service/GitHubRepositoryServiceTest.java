package com.repoaudit.worker.service;

import com.repoaudit.worker.config.SandboxProperties;
import com.repoaudit.worker.sandbox.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class GitHubRepositoryServiceTest {

    private DockerExecutor dockerExecutor;
    private SandboxProperties sandboxProperties;
    private GitHubRepositoryServiceImpl gitHubRepositoryService;

    @BeforeEach
    void setUp() {
        dockerExecutor = mock(DockerExecutor.class);
        sandboxProperties = new SandboxProperties();
        sandboxProperties.setImage("alpine/git:latest");
        sandboxProperties.setCpuLimit("1.0");
        sandboxProperties.setMemoryLimit("512m");
        sandboxProperties.setPidsLimit(100);
        sandboxProperties.setTimeoutSeconds(120L);

        gitHubRepositoryService = new GitHubRepositoryServiceImpl(dockerExecutor, sandboxProperties);
    }

    @Test
    @DisplayName("Requirement 1: Valid public GitHub URLs normalize successfully")
    void testValidPublicGitHubUrls() {
        String url1 = "https://github.com/spring-projects/spring-boot";
        String normalized1 = gitHubRepositoryService.validateAndNormalizeUrl(url1);
        assertEquals("https://github.com/spring-projects/spring-boot.git", normalized1);

        String url2 = "https://github.com/torvalds/linux.git";
        String normalized2 = gitHubRepositoryService.validateAndNormalizeUrl(url2);
        assertEquals("https://github.com/torvalds/linux.git", normalized2);

        String url3 = "http://github.com/owner/repo";
        String normalized3 = gitHubRepositoryService.validateAndNormalizeUrl(url3);
        assertEquals("https://github.com/owner/repo.git", normalized3);
    }

    @Test
    @DisplayName("Requirement 2: Invalid or malicious URLs are rejected")
    void testInvalidGitHubUrls() {
        assertThrows(IllegalArgumentException.class, () -> gitHubRepositoryService.validateAndNormalizeUrl("https://gitlab.com/owner/repo"));
        assertThrows(IllegalArgumentException.class, () -> gitHubRepositoryService.validateAndNormalizeUrl("http://localhost:8080/repo"));
        assertThrows(IllegalArgumentException.class, () -> gitHubRepositoryService.validateAndNormalizeUrl("https://github.com/owner/repo;rm -rf /"));
        assertThrows(IllegalArgumentException.class, () -> gitHubRepositoryService.validateAndNormalizeUrl("https://github.com/owner/repo`reboot`"));
        assertThrows(IllegalArgumentException.class, () -> gitHubRepositoryService.validateAndNormalizeUrl("https://github.com/../../etc/passwd"));
        assertThrows(IllegalArgumentException.class, () -> gitHubRepositoryService.validateAndNormalizeUrl(""));
        assertThrows(IllegalArgumentException.class, () -> gitHubRepositoryService.validateAndNormalizeUrl(null));
    }

    @Test
    @DisplayName("Requirement 3: Repository acquisition success")
    void testRepositoryAcquisitionSuccess(@TempDir Path tempDir) {
        Path repoPath = tempDir.resolve("repo");
        SandboxWorkspace workspace = new SandboxWorkspace("scan-123", "ws-123", tempDir, repoPath, "repoaudit-sandbox-123");

        when(dockerExecutor.execute(anyList(), anyLong()))
                .thenReturn(new DockerExecutionResult(0, "Cloning into 'repo'...", ""));

        gitHubRepositoryService.cloneRepository(workspace, "https://github.com/spring-projects/spring-boot");

        verify(dockerExecutor).execute(anyList(), anyLong());
    }

    @Test
    @DisplayName("Requirement 4: Repository acquisition failure (private / non-existent repo)")
    void testRepositoryAcquisitionFailure(@TempDir Path tempDir) {
        Path repoPath = tempDir.resolve("repo");
        SandboxWorkspace workspace = new SandboxWorkspace("scan-123", "ws-123", tempDir, repoPath, "repoaudit-sandbox-123");

        when(dockerExecutor.execute(anyList(), anyLong()))
                .thenReturn(new DockerExecutionResult(128, "", "fatal: could not read Username for 'https://github.com': No such device or address"));

        SandboxException ex = assertThrows(SandboxException.class, () ->
                gitHubRepositoryService.cloneRepository(workspace, "https://github.com/private/secret-repo"));

        assertTrue(ex.getMessage().contains("repository is private, does not exist, or could not be accessed"));
    }

    @Test
    @DisplayName("Requirement 12: No privileged execution and strict security options enforced")
    void testNoPrivilegedDockerConfiguration(@TempDir Path tempDir) {
        Path repoPath = tempDir.resolve("repo");
        SandboxWorkspace workspace = new SandboxWorkspace("scan-123", "ws-123", tempDir, repoPath, "repoaudit-sandbox-123");

        List<String> command = gitHubRepositoryService.buildDockerCloneCommand(workspace, "https://github.com/owner/repo.git");

        assertFalse(command.contains("--privileged"), "Command must NEVER include --privileged");
        assertTrue(command.contains("--cap-drop"));
        assertEquals("ALL", command.get(command.indexOf("--cap-drop") + 1));
        assertTrue(command.contains("--security-opt"));
        assertEquals("no-new-privileges:true", command.get(command.indexOf("--security-opt") + 1));
        assertTrue(command.contains("--memory"));
        assertEquals("512m", command.get(command.indexOf("--memory") + 1));
        assertTrue(command.contains("--cpus"));
        assertEquals("1.0", command.get(command.indexOf("--cpus") + 1));
        assertTrue(command.contains("--pids-limit"));
        assertEquals("100", command.get(command.indexOf("--pids-limit") + 1));
        assertTrue(command.contains("--network"));
        assertEquals("bridge", command.get(command.indexOf("--network") + 1));

        String mountArg = tempDir.toAbsolutePath().toString().replace('\\', '/') + ":/workspace:rw";
        assertTrue(command.contains(mountArg));
    }
}
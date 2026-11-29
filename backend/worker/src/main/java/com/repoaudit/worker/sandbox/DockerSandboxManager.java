package com.repoaudit.worker.sandbox;

import com.repoaudit.worker.config.SandboxProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
public class DockerSandboxManager implements SandboxManager {

    private static final Logger log = LoggerFactory.getLogger(DockerSandboxManager.class);

    private final DockerExecutor dockerExecutor;
    private final SandboxProperties sandboxProperties;
    private final Path sandboxRootDirectory;
    private final Path hostSandboxRootDirectory;

    public DockerSandboxManager(DockerExecutor dockerExecutor, SandboxProperties sandboxProperties) {
        this.dockerExecutor = dockerExecutor;
        this.sandboxProperties = sandboxProperties;
        this.sandboxRootDirectory = resolveSandboxRoot(sandboxProperties.getBaseDir());
        this.hostSandboxRootDirectory = resolveHostSandboxRoot(sandboxProperties.getHostBaseDir());
    }

    private Path resolveSandboxRoot(String baseDirProp) {
        Path root;
        if (baseDirProp != null && !baseDirProp.trim().isEmpty()) {
            root = Paths.get(baseDirProp.trim()).toAbsolutePath().normalize();
        } else {
            root = Paths.get(System.getProperty("java.io.tmpdir"), "repoaudit-sandboxes").toAbsolutePath().normalize();
        }
        try {
            Files.createDirectories(root);
        } catch (IOException e) {
            throw new SandboxException("Unable to initialize sandbox root directory: " + root, e);
        }
        return root;
    }

    /**
     * Resolves the REAL host-machine path that backs {@link #sandboxRootDirectory}.
     * This directory is NOT created or validated on this filesystem, because
     * from inside the worker container the host path generally does not exist
     * as such (it only exists on the actual Docker host). It is used purely as
     * a string to build "-v" bind mount arguments for commands sent to the
     * host's Docker daemon via docker.sock.
     *
     * Falls back to the container-internal sandbox root if no host base dir is
     * configured, which reproduces the historical (buggy) behavior and logs a
     * warning so misconfiguration is easy to spot.
     */
    private Path resolveHostSandboxRoot(String hostBaseDirProp) {
        if (hostBaseDirProp == null || hostBaseDirProp.trim().isEmpty()) {
            log.warn(
                    "repoaudit.sandbox.host-base-dir (REPOAUDIT_SANDBOX_HOST_BASE_DIR) is not set. "
                            + "Falling back to the container-internal sandbox base dir ({}) for Docker bind mounts. "
                            + "If the worker talks to the Docker daemon via a mounted docker.sock (Docker-outside-of-Docker), "
                            + "this WILL cause sibling containers to mount an unrelated, disconnected directory, "
                            + "and any in-process file checks in this worker will see an empty workspace.",
                    sandboxRootDirectory
            );
            return sandboxRootDirectory;
        }
        return Paths.get(hostBaseDirProp.trim()).normalize();
    }

    @Override
    public SandboxWorkspace createWorkspace(String scanId) {
        String sanitizedId = (scanId != null) ? scanId.replaceAll("[^a-zA-Z0-9-]", "") : "";
        if (sanitizedId.isEmpty()) {
            sanitizedId = UUID.randomUUID().toString();
        }

        String workspaceId = "scan-" + sanitizedId + "-" + System.currentTimeMillis();
        String containerName = "repoaudit-sandbox-" + sanitizedId;

        try {
            Path workspacePath = Files.createTempDirectory(sandboxRootDirectory, workspaceId + "-");

            if (!workspacePath.normalize().startsWith(sandboxRootDirectory)) {
                throw new SandboxException("Path traversal attempt detected during workspace creation");
            }

            Path repoPath = workspacePath.resolve("repo");
            Files.createDirectories(repoPath);

            // The temp directory name may differ slightly from workspaceId (Files.createTempDirectory
            // appends its own suffix), so derive the relative offset from the actual created path
            // rather than reconstructing workspaceId, to guarantee the host mount path matches exactly.
            Path relativeOffset = sandboxRootDirectory.relativize(workspacePath);
            Path hostMountPath = hostSandboxRootDirectory.resolve(relativeOffset.toString().replace('\\', '/'));

            log.info(
                    "Created isolated sandbox workspace for scan {}: containerPath={}, hostMountPath={}",
                    scanId,
                    workspacePath,
                    hostMountPath
            );

            return new SandboxWorkspace(scanId, workspaceId, workspacePath, repoPath, hostMountPath, containerName);
        } catch (IOException e) {
            throw new SandboxException("Failed to create temporary sandbox workspace: " + e.getMessage(), e);
        }
    }

    @Override
    public void cleanupWorkspace(SandboxWorkspace workspace) {
        if (workspace == null) {
            return;
        }
        log.info("Cleaning up sandbox workspace {} for scan {}", workspace.getWorkspaceId(), workspace.getScanId());

        try {
            dockerExecutor.execute(List.of("docker", "rm", "-f", workspace.getContainerName()), 10);
        } catch (Exception e) {
            log.debug("Container {} already removed or terminated: {}", workspace.getContainerName(), e.getMessage());
        }

        // NOTE: file cleanup below operates on this container's own filesystem view
        // (getHostPath()), which is correct since it's plain Java NIO file deletion,
        // not a Docker bind mount argument.
        Path hostPath = workspace.getHostPath();
        if (hostPath != null && Files.exists(hostPath)) {
            try {
                if (!hostPath.normalize().startsWith(sandboxRootDirectory)) {
                    log.error("Refusing to clean up directory outside sandbox root: {}", hostPath);
                    return;
                }

                Files.walkFileTree(hostPath, new SimpleFileVisitor<Path>() {
                    @Override
                    public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                        File f = file.toFile();
                        if (!f.canWrite()) {
                            f.setWritable(true);
                        }
                        Files.delete(file);
                        return FileVisitResult.CONTINUE;
                    }

                    @Override
                    public FileVisitResult postVisitDirectory(Path dir, IOException exc) throws IOException {
                        File d = dir.toFile();
                        if (!d.canWrite()) {
                            d.setWritable(true);
                        }
                        Files.delete(dir);
                        return FileVisitResult.CONTINUE;
                    }
                });
                log.info("Sandbox workspace directory removed: {}", hostPath);
            } catch (Exception e) {
                log.warn("Could not completely remove sandbox directory {}: {}. Registering deleteOnExit.", hostPath, e.getMessage());
                hostPath.toFile().deleteOnExit();
            }
        }
    }

    @Override
    public DockerExecutionResult runInSandbox(
            SandboxWorkspace workspace,
            String image,
            List<String> commandArgs,
            boolean enableNetwork,
            long timeoutSeconds) {

        List<String> cmd = new ArrayList<>();
        cmd.add("docker");
        cmd.add("run");
        cmd.add("--rm");
        cmd.add("--name");
        cmd.add(workspace.getContainerName() + "-scan-" + System.currentTimeMillis());

        cmd.add("--network");
        cmd.add(enableNetwork ? "bridge" : "none");

        cmd.add("--cpus");
        cmd.add(sandboxProperties.getCpuLimit());

        cmd.add("--memory");
        cmd.add(sandboxProperties.getMemoryLimit());

        cmd.add("--pids-limit");
        cmd.add(String.valueOf(sandboxProperties.getPidsLimit()));

        cmd.add("--cap-drop");
        cmd.add("ALL");

        cmd.add("--security-opt");
        cmd.add("no-new-privileges:true");

        if (sandboxProperties.getUser() != null && !sandboxProperties.getUser().trim().isEmpty()) {
            cmd.add("--user");
            cmd.add(sandboxProperties.getUser().trim());
        }

        // IMPORTANT: use the REAL host path here, not the container-internal path.
        // This command is executed against the HOST Docker daemon (via docker.sock),
        // so the "-v" source must be resolvable on the HOST filesystem.
        String hostMount = workspace.getHostMountPath().toString().replace('\\', '/');
        cmd.add("-v");
        cmd.add(hostMount + ":/workspace:rw");

        cmd.add("-w");
        cmd.add("/workspace");

        cmd.add(image);

        if (commandArgs != null && !commandArgs.isEmpty()) {
            cmd.addAll(commandArgs);
        }

        return dockerExecutor.execute(cmd, timeoutSeconds);
    }

    @Override
    public boolean isAvailable() {
        return dockerExecutor.isDockerAvailable();
    }

    public Path getSandboxRootDirectory() {
        return sandboxRootDirectory;
    }

    public Path getHostSandboxRootDirectory() {
        return hostSandboxRootDirectory;
    }
}
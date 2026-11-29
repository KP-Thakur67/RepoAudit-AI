package com.repoaudit.worker.sandbox;

import java.nio.file.Path;

public class SandboxWorkspace {

    private final String scanId;
    private final String workspaceId;
    private final Path hostPath;
    private final Path repositoryPath;
    private final Path hostMountPath;
    private final String containerName;

    public SandboxWorkspace(
            String scanId,
            String workspaceId,
            Path hostPath,
            Path repositoryPath,
            Path hostMountPath,
            String containerName) {

        this.scanId = scanId;
        this.workspaceId = workspaceId;
        this.hostPath = hostPath;
        this.repositoryPath = repositoryPath;
        this.hostMountPath = hostMountPath;
        this.containerName = containerName;
    }

    /**
     * Backward-compatible constructor for existing tests and callers.
     *
     * When no separate Docker host path is provided, the worker-visible
     * hostPath is also used as hostMountPath.
     */
    public SandboxWorkspace(
            String scanId,
            String workspaceId,
            Path hostPath,
            Path repositoryPath,
            String containerName) {

        this(
                scanId,
                workspaceId,
                hostPath,
                repositoryPath,
                hostPath,
                containerName
        );
    }

    public String getScanId() {
        return scanId;
    }

    public String getWorkspaceId() {
        return workspaceId;
    }

    /**
     * Path to the workspace root as seen from THIS (worker) container's own
     * filesystem. Use this for Java-side file operations such as cleanup.
     */
    public Path getHostPath() {
        return hostPath;
    }

    /**
     * Path to the cloned repository as seen from THIS (worker) container's
     * own filesystem. Use this for Java-side file operations such as
     * language detection and existence checks.
     */
    public Path getRepositoryPath() {
        return repositoryPath;
    }

    /**
     * The REAL path on the Docker HOST machine corresponding to this
     * workspace. This must be used as the source of "-v" bind mounts when
     * docker commands are executed through the mounted docker.sock.
     */
    public Path getHostMountPath() {
        return hostMountPath;
    }

    public String getContainerName() {
        return containerName;
    }

    @Override
    public String toString() {
        return "SandboxWorkspace{" +
                "scanId='" + scanId + '\'' +
                ", workspaceId='" + workspaceId + '\'' +
                ", hostPath=" + hostPath +
                ", repositoryPath=" + repositoryPath +
                ", hostMountPath=" + hostMountPath +
                ", containerName='" + containerName + '\'' +
                '}';
    }
}
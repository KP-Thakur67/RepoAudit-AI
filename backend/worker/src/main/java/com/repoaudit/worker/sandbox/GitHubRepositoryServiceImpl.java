package com.repoaudit.worker.sandbox;

import com.repoaudit.worker.config.SandboxProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class GitHubRepositoryServiceImpl
        implements GitHubRepositoryService {

    private static final Logger log =
            LoggerFactory.getLogger(
                    GitHubRepositoryServiceImpl.class
            );

    private static final Pattern GITHUB_URL_PATTERN =
            Pattern.compile(
                    "^https://github\\.com/([a-zA-Z0-9_.-]+)/([a-zA-Z0-9_.-]+?)(?:\\.git)?/?$"
            );

    private static final Pattern DISALLOWED_CHARS_PATTERN =
            Pattern.compile(
                    "[;&|`$<>\"'\\s\\n\\r\\\\]"
            );

    private final DockerExecutor dockerExecutor;
    private final SandboxProperties sandboxProperties;

    public GitHubRepositoryServiceImpl(
            DockerExecutor dockerExecutor,
            SandboxProperties sandboxProperties) {

        this.dockerExecutor = dockerExecutor;
        this.sandboxProperties = sandboxProperties;
    }

    @Override
    public String validateAndNormalizeUrl(
            String rawUrl) {

        if (rawUrl == null
                || rawUrl.trim().isEmpty()) {

            throw new IllegalArgumentException(
                    "Repository URL must not be empty"
            );
        }

        String trimmed =
                rawUrl.trim();

        if (DISALLOWED_CHARS_PATTERN
                .matcher(trimmed)
                .find()) {

            throw new IllegalArgumentException(
                    "Repository URL contains disallowed characters"
            );
        }

        if (trimmed.startsWith(
                "http://github.com/"
        )) {

            trimmed =
                    "https://"
                            + trimmed.substring(
                            "http://".length()
                    );
        }

        URI uri;

        try {

            uri =
                    URI.create(trimmed);

        } catch (Exception exception) {

            throw new IllegalArgumentException(
                    "Invalid repository URI",
                    exception
            );
        }

        String host =
                uri.getHost();

        if (host == null
                || (
                !host.equalsIgnoreCase("github.com")
                        && !host.equalsIgnoreCase(
                        "www.github.com"
                )
        )) {

            throw new IllegalArgumentException(
                    "Only public github.com repositories are supported. Provided host: "
                            + host
            );
        }

        Matcher matcher =
                GITHUB_URL_PATTERN.matcher(
                        trimmed
                );

        if (!matcher.matches()) {

            throw new IllegalArgumentException(
                    "Invalid GitHub repository URL format. Expected: https://github.com/owner/repository"
            );
        }

        String owner =
                matcher.group(1);

        String repo =
                matcher.group(2);

        if (owner.equals(".")
                || owner.equals("..")
                || repo.equals(".")
                || repo.equals("..")) {

            throw new IllegalArgumentException(
                    "Path traversal segments are not allowed"
            );
        }

        return String.format(
                "https://github.com/%s/%s.git",
                owner,
                repo
        );
    }

    @Override
    public void cloneRepository(
            SandboxWorkspace workspace,
            String repositoryUrl) {

        String validatedUrl =
                validateAndNormalizeUrl(
                        repositoryUrl
                );

        log.info(
                "Cloning repository {} into sandbox workspace {}",
                validatedUrl,
                workspace.getWorkspaceId()
        );

        List<String> dockerCommand =
                buildDockerCloneCommand(
                        workspace,
                        validatedUrl
                );

        DockerExecutionResult result =
                dockerExecutor.execute(
                        dockerCommand,
                        sandboxProperties
                                .getTimeoutSeconds()
                );

        if (!result.isSuccess()) {

            String errorDetails =
                    result.stderr().isEmpty()
                            ? result.stdout()
                            : result.stderr();

            log.error(
                    "Git clone failed. Exit code: {}. Error: {}",
                    result.exitCode(),
                    errorDetails
            );

            if (errorDetails.contains(
                    "could not read Username"
            )
                    || errorDetails.contains(
                    "Repository not found"
            )
                    || errorDetails.contains(
                    "Authentication failed"
            )) {

                throw new SandboxException(
                        "Repository acquisition failed: repository is private, does not exist, or could not be accessed."
                );
            }

            throw new SandboxException(
                    "Repository acquisition failed (exit code "
                            + result.exitCode()
                            + "): "
                            + errorDetails
            );
        }

        log.info(
                "Successfully cloned repository {} into sandbox workspace {}",
                validatedUrl,
                workspace.getWorkspaceId()
        );
    }

    public List<String> buildDockerCloneCommand(
            SandboxWorkspace workspace,
            String validatedUrl) {

        List<String> command =
                new ArrayList<>();

        command.add("docker");
        command.add("run");
        command.add("--rm");

        command.add("--name");
        command.add(
                workspace.getContainerName()
        );

        command.add("--network");
        command.add("bridge");

        command.add("--cpus");
        command.add(
                sandboxProperties.getCpuLimit()
        );

        command.add("--memory");
        command.add(
                sandboxProperties.getMemoryLimit()
        );

        command.add("--pids-limit");
        command.add(
                String.valueOf(
                        sandboxProperties.getPidsLimit()
                )
        );

        command.add("--cap-drop");
        command.add("ALL");

        command.add("--security-opt");
        command.add(
                "no-new-privileges:true"
        );

        if (sandboxProperties.getUser() != null
                && !sandboxProperties
                .getUser()
                .trim()
                .isEmpty()) {

            command.add("--user");

            command.add(
                    sandboxProperties
                            .getUser()
                            .trim()
            );
        }

        String hostMount =
                workspace
                        .getHostMountPath()
                        .toString()
                        .replace('\\', '/');

        command.add("-v");

        command.add(
                hostMount
                        + ":/workspace:rw"
        );

        command.add("-w");
        command.add("/workspace");

        command.add(
                sandboxProperties.getImage()
        );

        command.add("clone");

        command.add("--depth");
        command.add("1");

        command.add("--single-branch");

        command.add(validatedUrl);

        command.add("repo");

        return command;
    }
}
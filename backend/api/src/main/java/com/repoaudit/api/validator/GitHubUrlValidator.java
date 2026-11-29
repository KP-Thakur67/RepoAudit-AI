package com.repoaudit.api.validator;

import org.springframework.stereotype.Component;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
public class GitHubUrlValidator {

    private static final Pattern GITHUB_REPO_PATTERN = Pattern.compile(
            "^https://github\\.com/([a-zA-Z0-9](?:[a-zA-Z0-9]|-(?=[a-zA-Z0-9])){0,38})/([a-zA-Z0-9_.-]+?)(?:\\.git)?/?$"
    );

    public record ParsedGitHubUrl(String owner, String repositoryName, String normalizedUrl) {}

    public ParsedGitHubUrl validateAndParse(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            throw new IllegalArgumentException("repositoryUrl is required and cannot be blank");
        }

        String trimmed = rawUrl.trim();
        Matcher matcher = GITHUB_REPO_PATTERN.matcher(trimmed);

        if (!matcher.matches()) {
            throw new IllegalArgumentException(
                    "Invalid GitHub repository URL: " + rawUrl + ". Only public GitHub repository URLs are accepted (e.g. https://github.com/owner/repo)."
            );
        }

        String owner = matcher.group(1);
        String name = matcher.group(2);

        if (name.endsWith(".git")) {
            name = name.substring(0, name.length() - 4);
        }

        if (name.isBlank()) {
            throw new IllegalArgumentException("Repository name cannot be blank in URL: " + rawUrl);
        }

        String normalizedUrl = "https://github.com/" + owner + "/" + name;
        return new ParsedGitHubUrl(owner, name, normalizedUrl);
    }
}
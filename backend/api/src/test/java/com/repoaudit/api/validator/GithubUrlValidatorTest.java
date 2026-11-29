package com.repoaudit.api.validator;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class GitHubUrlValidatorTest {

    private final GitHubUrlValidator validator = new GitHubUrlValidator();

    @Test
    @DisplayName("Valid standard GitHub URL is correctly parsed and normalized")
    void shouldParseValidStandardUrl() {
        GitHubUrlValidator.ParsedGitHubUrl parsed = validator.validateAndParse("https://github.com/torvalds/linux");

        assertNotNull(parsed);
        assertEquals("torvalds", parsed.owner());
        assertEquals("linux", parsed.repositoryName());
        assertEquals("https://github.com/torvalds/linux", parsed.normalizedUrl());
    }

    @Test
    @DisplayName("Valid GitHub URL with .git suffix is stripped and normalized")
    void shouldParseUrlWithGitSuffix() {
        GitHubUrlValidator.ParsedGitHubUrl parsed = validator.validateAndParse("https://github.com/spring-projects/spring-boot.git");

        assertNotNull(parsed);
        assertEquals("spring-projects", parsed.owner());
        assertEquals("spring-boot", parsed.repositoryName());
        assertEquals("https://github.com/spring-projects/spring-boot", parsed.normalizedUrl());
    }

    @Test
    @DisplayName("Valid GitHub URL with trailing slash is parsed cleanly")
    void shouldParseUrlWithTrailingSlash() {
        GitHubUrlValidator.ParsedGitHubUrl parsed = validator.validateAndParse("https://github.com/facebook/react/");

        assertNotNull(parsed);
        assertEquals("facebook", parsed.owner());
        assertEquals("react", parsed.repositoryName());
        assertEquals("https://github.com/facebook/react", parsed.normalizedUrl());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "",
            "   ",
            "http://github.com/owner/repo",
            "https://gitlab.com/owner/repo",
            "https://bitbucket.org/owner/repo",
            "https://github.com/owner",
            "https://github.com",
            "https://github.com/owner/repo/pull/1",
            "https://github.com.evil.com/owner/repo",
            "git@github.com:owner/repo.git",
            "ftp://github.com/owner/repo"
    })
    @DisplayName("Invalid or non-public GitHub URLs throw IllegalArgumentException")
    void shouldRejectInvalidUrls(String url) {
        assertThrows(IllegalArgumentException.class, () -> validator.validateAndParse(url));
    }
}
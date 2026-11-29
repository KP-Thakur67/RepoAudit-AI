package com.repoaudit.worker.sandbox;

public interface GitHubRepositoryService {

    String validateAndNormalizeUrl(String rawUrl);

    void cloneRepository(
            SandboxWorkspace workspace,
            String repositoryUrl
    );
}
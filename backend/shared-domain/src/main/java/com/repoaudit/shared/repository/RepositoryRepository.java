package com.repoaudit.shared.repository;

import com.repoaudit.shared.entity.Repository;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

@org.springframework.stereotype.Repository
public interface RepositoryRepository extends JpaRepository<Repository, UUID> {

    Optional<Repository> findByGithubUrl(String githubUrl);

    Optional<Repository> findByOwnerAndName(String owner, String name);

    boolean existsByGithubUrl(String githubUrl);
}
package com.repoaudit.api.service.impl;

import com.repoaudit.api.dto.FindingResponseDto;
import com.repoaudit.api.dto.request.CreateScanRequest;
import com.repoaudit.api.dto.response.ScanResponse;
import com.repoaudit.api.exception.ScanNotFoundException;
import com.repoaudit.api.queue.ScanCreatedEvent;
import com.repoaudit.api.service.ScanService;
import com.repoaudit.api.validator.GitHubUrlValidator;
import com.repoaudit.shared.entity.Finding;
import com.repoaudit.shared.entity.Repository;
import com.repoaudit.shared.entity.Scan;
import com.repoaudit.shared.enums.FindingCategory;
import com.repoaudit.shared.enums.Severity;
import com.repoaudit.shared.enums.ScanStatus;
import com.repoaudit.shared.repository.FindingRepository;
import com.repoaudit.shared.repository.RepositoryRepository;
import com.repoaudit.shared.repository.ScanRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class ScanServiceImpl implements ScanService {

    private static final Logger log =
            LoggerFactory.getLogger(ScanServiceImpl.class);

    private final ScanRepository scanRepository;
    private final RepositoryRepository repositoryRepository;
    private final FindingRepository findingRepository;
    private final GitHubUrlValidator githubUrlValidator;
    private final ApplicationEventPublisher eventPublisher;

    public ScanServiceImpl(
            ScanRepository scanRepository,
            RepositoryRepository repositoryRepository,
            FindingRepository findingRepository,
            GitHubUrlValidator githubUrlValidator,
            ApplicationEventPublisher eventPublisher) {

        this.scanRepository = scanRepository;
        this.repositoryRepository = repositoryRepository;
        this.findingRepository = findingRepository;
        this.githubUrlValidator = githubUrlValidator;
        this.eventPublisher = eventPublisher;
    }

    @Override
    @Transactional
    public ScanResponse createScan(CreateScanRequest request) {

        GitHubUrlValidator.ParsedGitHubUrl parsed =
                githubUrlValidator.validateAndParse(
                        request.repositoryUrl()
                );

        Repository repository = repositoryRepository
                .findByGithubUrl(parsed.normalizedUrl())
                .orElseGet(() ->
                        repositoryRepository.save(
                                new Repository(
                                        parsed.normalizedUrl(),
                                        parsed.owner(),
                                        parsed.repositoryName(),
                                        "main"
                                )
                        )
                );

        Scan scan = new Scan(
                repository.getId(),
                ScanStatus.QUEUED
        );

        Scan saved = scanRepository.save(scan);

        log.info(
                "Created scan with id: {} for repository: {}",
                saved.getId(),
                repository.getGithubUrl()
        );

        /*
         * Queue the scan only after the database transaction commits.
         * ScanQueueListener receives this event and pushes the job
         * to Redis.
         */
        eventPublisher.publishEvent(
                new ScanCreatedEvent(saved.getId())
        );

        return ScanResponse.fromEntity(
                saved,
                repository.getGithubUrl()
        );
    }

    @Override
    @Transactional(readOnly = true)
    public ScanResponse getScan(UUID scanId) {

        Scan scan = scanRepository.findById(scanId)
                .orElseThrow(() ->
                        new ScanNotFoundException(
                                "Scan not found with id: " + scanId
                        )
                );

        Repository repository = repositoryRepository
                .findById(scan.getRepositoryId())
                .orElseThrow(() ->
                        new ScanNotFoundException(
                                "Repository not found for scan: " + scanId
                        )
                );

        return ScanResponse.fromEntity(
                scan,
                repository.getGithubUrl()
        );
    }

    @Override
    @Transactional(readOnly = true)
    public List<FindingResponseDto> getFindings(
            UUID scanId,
            Severity severity,
            FindingCategory category,
            String scanner) {

        if (!scanRepository.existsById(scanId)) {
            throw new ScanNotFoundException(
                    "Scan not found with id: " + scanId
            );
        }

        List<Finding> findings =
                findingRepository.findByScanIdOrderByCreatedAtDesc(
                        scanId
                );

        return findings.stream()
                .filter(f ->
                        severity == null
                                || f.getSeverity() == severity
                )
                .filter(f ->
                        category == null
                                || f.getCategory() == category
                )
                .filter(f ->
                        scanner == null
                                || (
                                f.getScanner() != null
                                        && f.getScanner()
                                        .equalsIgnoreCase(
                                                scanner.trim()
                                        )
                        )
                )
                .map(FindingResponseDto::from)
                .toList();
    }
}
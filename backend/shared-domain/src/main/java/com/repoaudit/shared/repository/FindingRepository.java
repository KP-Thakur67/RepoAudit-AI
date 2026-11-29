package com.repoaudit.shared.repository;

import com.repoaudit.shared.entity.Finding;
import com.repoaudit.shared.enums.FindingCategory;
import com.repoaudit.shared.enums.Severity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Collection;
import java.util.UUID;

@Repository
public interface FindingRepository extends JpaRepository<Finding, UUID> {

    List<Finding> findByScanIdOrderByCreatedAtDesc(UUID scanId);

    List<Finding> findByScanIdAndSeverityOrderByCreatedAtDesc(
            UUID scanId,
            Severity severity
    );

    List<Finding> findByScanIdAndCategoryOrderByCreatedAtDesc(
            UUID scanId,
            FindingCategory category
    );

    boolean existsByScanIdAndFingerprint(UUID scanId, String fingerprint);

    List<Finding> findByFingerprintIn(Collection<String> fingerprints);
}
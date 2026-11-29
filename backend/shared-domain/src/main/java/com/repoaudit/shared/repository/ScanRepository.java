package com.repoaudit.shared.repository;

import com.repoaudit.shared.entity.Scan;
import com.repoaudit.shared.enums.ScanStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface ScanRepository extends JpaRepository<Scan, UUID> {

    List<Scan> findByRepositoryIdOrderByCreatedAtDesc(UUID repositoryId);

    List<Scan> findByStatus(ScanStatus status);
}
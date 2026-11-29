package com.repoaudit.shared.repository;

import com.repoaudit.shared.entity.ScannerExecution;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.UUID;
import java.util.Optional;

public interface ScannerExecutionRepository extends JpaRepository<ScannerExecution, UUID> {
    List<ScannerExecution> findByScanIdOrderByScannerNameAsc(UUID scanId);
    Optional<ScannerExecution> findByScanIdAndScannerName(UUID scanId, String scannerName);
    void deleteByScanId(UUID scanId);
}

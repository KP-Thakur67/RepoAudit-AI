package com.repoaudit.worker.scanner;

import com.repoaudit.shared.entity.Finding;
import com.repoaudit.shared.enums.FindingCategory;
import com.repoaudit.shared.enums.Severity;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ScannerFindingDeduplicatorTest {
    private final ScannerFindingDeduplicator deduplicator = new ScannerFindingDeduplicator();

    @Test
    void preservesSameAdvisoryForDifferentAffectedVersionsAndMergesExactDuplicates() {
        Finding versionOne = finding("1.0");
        Finding duplicateVersionOne = finding("1.0");
        Finding versionTwo = finding("2.0");

        List<Finding> result = deduplicator.deduplicate(List.of(versionOne, duplicateVersionOne, versionTwo));

        assertEquals(2, result.size());
        assertEquals(List.of("1.0", "2.0"), result.stream().map(Finding::getDependencyVersion).toList());
    }

    private Finding finding(String version) {
        Finding finding = new Finding();
        finding.setScanner("OSV-Scanner");
        finding.setCategory(FindingCategory.DEPENDENCY);
        finding.setSeverity(Severity.HIGH);
        finding.setRuleId("GHSA-example");
        finding.setVulnerabilityId("CVE-2026-12345");
        finding.setDependencyName("org.example:library");
        finding.setDependencyVersion(version);
        finding.setFilePath("pom.xml");
        finding.setTitle("Example advisory");
        return finding;
    }
}

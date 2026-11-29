package com.repoaudit.api.ai.remediation;

import com.repoaudit.api.dto.remediation.RemediationResponse;
import com.repoaudit.shared.entity.Finding;

public interface RemediationGenerator {
    RemediationResponse generate(Finding finding);
}


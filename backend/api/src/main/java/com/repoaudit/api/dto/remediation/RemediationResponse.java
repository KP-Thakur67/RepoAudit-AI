package com.repoaudit.api.dto.remediation;

import java.util.List;

public record RemediationResponse(
        String summary,
        String rootCause,
        String riskExplanation,
        String recommendedFix,
        List<String> stepByStepInstructions,
        String codeBefore,
        String codeAfter,
        DependencyUpgrade dependencyUpgrade,
        String fixedVersion,
        List<String> verificationSteps,
        List<String> warnings,
        double confidence,
        boolean cached
) {
    public RemediationResponse withCached(boolean value) {
        return new RemediationResponse(
                summary,
                rootCause,
                riskExplanation,
                recommendedFix,
                stepByStepInstructions,
                codeBefore,
                codeAfter,
                dependencyUpgrade,
                fixedVersion,
                verificationSteps,
                warnings,
                confidence,
                value
        );
    }
}


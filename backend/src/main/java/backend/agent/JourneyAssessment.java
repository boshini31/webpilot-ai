package backend.agent;

import java.util.List;

public record JourneyAssessment(
        String status,
        String summary,
        int pagesInspected,
        int internalPagesDiscovered,
        int effectiveSteps,
        int refusedSteps,
        int approvalSteps,
        int failedSteps,
        int rejectedAnswers,
        List<JourneyFinding> findings,
        List<String> notTested) {
}
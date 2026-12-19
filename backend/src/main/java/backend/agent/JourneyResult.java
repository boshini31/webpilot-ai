package backend.agent;

import java.util.List;

public record JourneyResult(
        boolean success,
        String reason,
        String personaName,
        String goal,
        String outcome,
        int actionsUsed,
        int maxActions,
        List<JourneyStep> steps,
        List<String> pagesVisited,
        List<String> promptInjectionIndicators,
        List<String> blockedRequests,JourneyAssessment assessment) {

    public static JourneyResult failed(String reason) {
        return new JourneyResult(false, reason, null, null, null, 0, 0,
                List.of(), List.of(), List.of(), List.of(), null);
    }
}
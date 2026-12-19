package backend.agent;

public record JourneyStep(
        int number,
        String action,
        String targetId,
        String targetText,
        String targetUrl,
        String reason,
        String verdict,
        String rule,
        String outcome,
        String pageUrl,
        String pageTitle,
        String screenshotFile,
        String timestamp) {
}
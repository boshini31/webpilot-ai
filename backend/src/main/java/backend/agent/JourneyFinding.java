package backend.agent;

public record JourneyFinding(
        String type,            // FAILED_ACTION or HTTP_ERROR_PAGE
        String title,
        String observation,
        int stepNumber,         // 0 = not tied to a specific step
        String pageUrl,
        String screenshotFile) {
}
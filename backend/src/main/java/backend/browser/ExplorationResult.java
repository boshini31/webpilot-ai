package backend.browser;

import java.util.List;

public record ExplorationResult(
        boolean success,
        String startUrl,
        List<PageInfo> pages,
        List<String> skippedLinks,
        List<String> blockedRequests,
        List<String> consoleErrors,
        String reason) {

    public static ExplorationResult failed(String reason) {
        return new ExplorationResult(false, null, List.of(), List.of(), List.of(), List.of(), reason);
    }
}
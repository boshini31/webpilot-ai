package backend.browser;

import java.util.List;

public record SnapshotResult(
        boolean success,
        String finalUrl,
        String title,
        Integer statusCode,
        String screenshotFile,
        List<String> blockedRequests,
        List<String> consoleErrors,
        String reason) {

    public static SnapshotResult failed(String reason) {
        return new SnapshotResult(false, null, null, null, null, List.of(), List.of(), reason);
    }
}
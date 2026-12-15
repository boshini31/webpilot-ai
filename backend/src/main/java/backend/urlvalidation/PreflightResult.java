package backend.urlvalidation;

import java.util.List;

public record PreflightResult(
        boolean allowed,
        String finalUrl,
        Integer statusCode,
        List<String> redirectChain,
        String reason) {

    public static PreflightResult rejected(String reason) {
        return new PreflightResult(false, null, null, List.of(), reason);
    }

    public static PreflightResult rejected(List<String> chain, String reason) {
        return new PreflightResult(false, null, null, List.copyOf(chain), reason);
    }

    public static PreflightResult reached(List<String> chain, String finalUrl, int status) {
        return new PreflightResult(true, finalUrl, status, List.copyOf(chain), null);
    }
}
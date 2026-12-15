package backend.urlvalidation;

public record UrlValidationResult(boolean allowed, String normalizedUrl, String reason) {

    public static UrlValidationResult ok(String normalizedUrl) {
        return new UrlValidationResult(true, normalizedUrl, null);
    }

    public static UrlValidationResult rejected(String reason) {
        return new UrlValidationResult(false, null, reason);
    }
}

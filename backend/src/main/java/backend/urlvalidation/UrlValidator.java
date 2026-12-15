package backend.urlvalidation;
import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.util.Set;

import org.springframework.stereotype.Service;

@Service
public class UrlValidator {

    private static final int MAX_URL_LENGTH = 2048;
    private static final Set<String> ALLOWED_SCHEMES = Set.of("http", "https");
    private static final Set<Integer> ALLOWED_PORTS = Set.of(80, 443);

    public UrlValidationResult validate(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            return UrlValidationResult.rejected("A website URL is required.");
        }

        String candidate = rawUrl.trim();
        if (candidate.length() > MAX_URL_LENGTH) {
            return UrlValidationResult.rejected("The URL is too long.");
        }

        URI uri;
        try {
            uri = new URI(candidate);
        } catch (URISyntaxException e) {
            return UrlValidationResult.rejected("The URL is not valid.");
        }

        String scheme = uri.getScheme();
        if (scheme == null || !ALLOWED_SCHEMES.contains(scheme.toLowerCase())) {
            return UrlValidationResult.rejected("Only http and https URLs are allowed.");
        }

        if (uri.getUserInfo() != null) {
            return UrlValidationResult.rejected("URLs containing a username or password are not allowed.");
        }

        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            return UrlValidationResult.rejected("The URL must contain a valid host name.");
        }

        int port = uri.getPort() != -1 ? uri.getPort()
                : ("https".equalsIgnoreCase(scheme) ? 443 : 80);
        if (!ALLOWED_PORTS.contains(port)) {
            return UrlValidationResult.rejected("Only ports 80 and 443 are allowed.");
        }

        InetAddress[] addresses;
        try {
            addresses = InetAddress.getAllByName(host);
        } catch (UnknownHostException e) {
            return UrlValidationResult.rejected("The website address could not be resolved.");
        }

        // Check EVERY address the name resolves to, not just the first one.
        for (InetAddress address : addresses) {
            if (IpAddressPolicy.isBlocked(address)) {
                return UrlValidationResult.rejected(
                        "This address points to a restricted or internal network and cannot be analyzed.");
            }
        }

        return UrlValidationResult.ok(uri.toString());
    }
}

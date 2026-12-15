package backend.urlvalidation;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.springframework.stereotype.Service;

/**
 * Checks that a website is reachable, following redirects manually
 * so that EVERY hop is validated before we connect to it.
 */
@Service
public class PreflightService {

    private static final int MAX_REDIRECTS = 5;
    private static final Set<Integer> REDIRECT_CODES = Set.of(301, 302, 303, 307, 308);

    private final UrlValidator urlValidator;

    // Redirect.NEVER: the HTTP client must not follow redirects on its own.
    private final HttpClient client = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NEVER)
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    public PreflightService(UrlValidator urlValidator) {
        this.urlValidator = urlValidator;
    }

    public PreflightResult check(String startUrl) {
        List<String> chain = new ArrayList<>();
        String current = startUrl;

        for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
            UrlValidationResult validation = urlValidator.validate(current);
            if (!validation.allowed()) {
                String reason = hop == 0
                        ? validation.reason()
                        : "A redirect led to a blocked destination: " + validation.reason();
                return PreflightResult.rejected(chain, reason);
            }

            String safeUrl = validation.normalizedUrl();
            chain.add(safeUrl);

            HttpResponse<java.io.InputStream> response;
            try {
                HttpRequest request = HttpRequest.newBuilder(URI.create(safeUrl))
                        .timeout(Duration.ofSeconds(10))
                        .header("User-Agent", "WebPilotAI-Preflight/0.1")
                        .GET()
                        .build();
                response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
            } catch (IOException e) {
                return PreflightResult.rejected(chain, "The website could not be reached.");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return PreflightResult.rejected(chain, "The check was interrupted.");
            }

            // We only need the status and headers, so close the body without reading it.
            try {
                response.body().close();
            } catch (IOException ignored) {
                // nothing to recover
            }

            int status = response.statusCode();

            if (REDIRECT_CODES.contains(status)) {
                Optional<String> location = response.headers().firstValue("Location");
                if (location.isEmpty()) {
                    return PreflightResult.rejected(chain, "The website sent a redirect without a destination.");
                }
                try {
                    current = URI.create(safeUrl).resolve(location.get()).toString();
                } catch (IllegalArgumentException e) {
                    return PreflightResult.rejected(chain, "The website sent an invalid redirect.");
                }
                continue; // validate the new destination at the top of the loop
            }

            if (status >= 400) {
                return PreflightResult.rejected(chain, "The website responded with HTTP status " + status + ".");
            }

            return PreflightResult.reached(chain, safeUrl, status);
        }

        return PreflightResult.rejected(chain, "Too many redirects (limit " + MAX_REDIRECTS + ").");
    }
}
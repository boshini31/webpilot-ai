package backend.urlvalidation;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/url-check")
public class UrlCheckController {

    public record UrlCheckRequest(String url, boolean authorized) {
    }

    private final PreflightService preflightService;

    public UrlCheckController(PreflightService preflightService) {
        this.preflightService = preflightService;
    }

    @PostMapping
    public PreflightResult check(@RequestBody UrlCheckRequest request) {
        if (!request.authorized()) {
            return PreflightResult.rejected(
                    "You must confirm that you own this website or have permission to test it.");
        }
        return preflightService.check(request.url());
    }
}
package backend.understanding;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import backend.browser.BrowserService;
import backend.browser.ExplorationResult;
import backend.urlvalidation.PreflightResult;
import backend.urlvalidation.PreflightService;

@RestController
@RequestMapping("/api/understanding")
public class UnderstandingController {

    public record Request(String url, boolean authorized, Integer maxPages) {
    }

    public record Response(boolean success, String reason, WebsiteUnderstanding understanding) {
    }

    private final PreflightService preflightService;
    private final BrowserService browserService;
    private final UnderstandingService understandingService;

    public UnderstandingController(PreflightService preflightService, BrowserService browserService,
                                   UnderstandingService understandingService) {
        this.preflightService = preflightService;
        this.browserService = browserService;
        this.understandingService = understandingService;
    }

    @PostMapping
    public Response analyze(@RequestBody Request request) {
        if (!request.authorized()) {
            return new Response(false,
                    "You must confirm that you own this website or have permission to test it.", null);
        }
        PreflightResult preflight = preflightService.check(request.url());
        if (!preflight.allowed()) {
            return new Response(false, preflight.reason(), null);
        }
        int maxPages = request.maxPages() == null ? 3 : request.maxPages();
        ExplorationResult exploration = browserService.explore(preflight.finalUrl(), maxPages);
        if (!exploration.success()) {
            return new Response(false, exploration.reason(), null);
        }
        return new Response(true, null,
                understandingService.analyze(exploration.startUrl(), exploration.pages()));
    }
}
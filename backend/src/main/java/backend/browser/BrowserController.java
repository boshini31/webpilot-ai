package backend.browser;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import backend.urlvalidation.PreflightResult;
import backend.urlvalidation.PreflightService;

@RestController
@RequestMapping("/api/browser")
public class BrowserController {

    public record SnapshotRequest(String url, boolean authorized) {
    }

    public record ExploreRequest(String url, boolean authorized, Integer maxPages) {
    }

    private static final String NOT_AUTHORIZED =
            "You must confirm that you own this website or have permission to test it.";

    private final PreflightService preflightService;
    private final BrowserService browserService;

    public BrowserController(PreflightService preflightService, BrowserService browserService) {
        this.preflightService = preflightService;
        this.browserService = browserService;
    }

    @PostMapping("/snapshot")
    public SnapshotResult snapshot(@RequestBody SnapshotRequest request) {
        if (!request.authorized()) {
            return SnapshotResult.failed(NOT_AUTHORIZED);
        }
        PreflightResult preflight = preflightService.check(request.url());
        if (!preflight.allowed()) {
            return SnapshotResult.failed(preflight.reason());
        }
        return browserService.snapshot(preflight.finalUrl());
    }

    @PostMapping("/explore")
    public ExplorationResult explore(@RequestBody ExploreRequest request) {
        if (!request.authorized()) {
            return ExplorationResult.failed(NOT_AUTHORIZED);
        }
        PreflightResult preflight = preflightService.check(request.url());
        if (!preflight.allowed()) {
            return ExplorationResult.failed(preflight.reason());
        }
        int maxPages = request.maxPages() == null ? 3 : request.maxPages();
        return browserService.explore(preflight.finalUrl(), maxPages);
    }
}
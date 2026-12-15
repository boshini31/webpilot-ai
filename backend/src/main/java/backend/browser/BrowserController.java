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

    private final PreflightService preflightService;
    private final BrowserService browserService;

    public BrowserController(PreflightService preflightService, BrowserService browserService) {
        this.preflightService = preflightService;
        this.browserService = browserService;
    }

    @PostMapping("/snapshot")
    public SnapshotResult snapshot(@RequestBody SnapshotRequest request) {
        if (!request.authorized()) {
            return SnapshotResult.failed(
                    "You must confirm that you own this website or have permission to test it.");
        }
        PreflightResult preflight = preflightService.check(request.url());
        if (!preflight.allowed()) {
            return SnapshotResult.failed(preflight.reason());
        }
        return browserService.snapshot(preflight.finalUrl());
    }
}
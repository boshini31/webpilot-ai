package backend.agent;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import backend.browser.BrowserService;
import backend.browser.ExplorationResult;
import backend.urlvalidation.PreflightResult;
import backend.urlvalidation.PreflightService;

@RestController
@RequestMapping("/api/agent")
public class AgentController {

    public record Request(String url, boolean authorized) {
    }

    public record Response(boolean success, String reason, ElementMenu menu) {
    }

    private final PreflightService preflightService;
    private final BrowserService browserService;

    public AgentController(PreflightService preflightService, BrowserService browserService) {
        this.preflightService = preflightService;
        this.browserService = browserService;
    }

    /** Shows what the AI would be allowed to refer to. Useful for checking the menu by eye. */
    @PostMapping("/menu")
    public Response menu(@RequestBody Request request) {
        if (!request.authorized()) {
            return new Response(false,
                    "You must confirm that you own this website or have permission to test it.", null);
        }
        PreflightResult preflight = preflightService.check(request.url());
        if (!preflight.allowed()) {
            return new Response(false, preflight.reason(), null);
        }
        ExplorationResult exploration = browserService.explore(preflight.finalUrl(), 1);
        if (!exploration.success()) {
            return new Response(false, exploration.reason(), null);
        }
        return new Response(true, null, ElementMenu.from(exploration.pages().get(0), 40));
    }
}
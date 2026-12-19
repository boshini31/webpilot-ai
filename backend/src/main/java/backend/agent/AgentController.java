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

    public record JourneyRequest(String url, boolean authorized, Integer maxActions, Integer personaIndex) {
    }

    private static final String NOT_AUTHORIZED =
            "You must confirm that you own this website or have permission to test it.";

    private final PreflightService preflightService;
    private final BrowserService browserService;
    private final AgentService agentService;

    public AgentController(PreflightService preflightService, BrowserService browserService,
                           AgentService agentService) {
        this.preflightService = preflightService;
        this.browserService = browserService;
        this.agentService = agentService;
    }

    /** Shows what the AI would be allowed to refer to. */
    @PostMapping("/menu")
    public Response menu(@RequestBody Request request) {
        if (!request.authorized()) {
            return new Response(false, NOT_AUTHORIZED, null);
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

    /** Runs one AI-guided visitor journey. Authorization and preflight come first, always. */
    @PostMapping("/journey")
    public JourneyResult journey(@RequestBody JourneyRequest request) {
        if (!request.authorized()) {
            return JourneyResult.failed(NOT_AUTHORIZED);
        }
        PreflightResult preflight = preflightService.check(request.url());
        if (!preflight.allowed()) {
            return JourneyResult.failed(preflight.reason());
        }
                int maxActions = request.maxActions() == null ? 8 : request.maxActions();
        return agentService.run(preflight.finalUrl(), request.personaIndex(), maxActions);
    }
}
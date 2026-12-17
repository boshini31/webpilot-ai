package backend.ai;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import backend.browser.BrowserService;
import backend.browser.ExplorationResult;
import backend.understanding.UnderstandingService;
import backend.understanding.WebsiteUnderstanding;
import backend.urlvalidation.PreflightResult;
import backend.urlvalidation.PreflightService;

@RestController
@RequestMapping("/api/ai")
public class AiController {

    public record Request(String url, boolean authorized, Integer maxPages) {
    }

    public record Response(boolean success, String reason, WebsiteUnderstanding ruleBased,
                           AiUnderstandingService.Result ai, Boolean categoriesAgree) {
    }

    private final PreflightService preflightService;
    private final BrowserService browserService;
    private final UnderstandingService understandingService;
    private final AiUnderstandingService aiService;

    public AiController(PreflightService preflightService, BrowserService browserService,
                        UnderstandingService understandingService, AiUnderstandingService aiService) {
        this.preflightService = preflightService;
        this.browserService = browserService;
        this.understandingService = understandingService;
        this.aiService = aiService;
    }

    @PostMapping("/understanding")
    public Response analyze(@RequestBody Request request) {
        if (!request.authorized()) {
            return new Response(false,
                    "You must confirm that you own this website or have permission to test it.",
                    null, null, null);
        }
        PreflightResult preflight = preflightService.check(request.url());
        if (!preflight.allowed()) {
            return new Response(false, preflight.reason(), null, null, null);
        }
        int maxPages = request.maxPages() == null ? 3 : request.maxPages();
        ExplorationResult exploration = browserService.explore(preflight.finalUrl(), maxPages);
        if (!exploration.success()) {
            return new Response(false, exploration.reason(), null, null, null);
        }

        WebsiteUnderstanding ruleBased = understandingService.analyze(exploration.startUrl(), exploration.pages());
        AiUnderstandingService.Result ai = aiService.refine(exploration.pages());

        // Both answers are returned side by side. The AI does not silently overwrite the rules.
        Boolean agree = ai.success() ? ai.understanding().category() == ruleBased.category() : null;
        return new Response(true, null, ruleBased, ai, agree);
    }
}
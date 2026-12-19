package backend.agent;

import java.net.URI;
import java.util.Optional;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import backend.browser.LinkSafety;
import backend.urlvalidation.UrlValidationResult;
import backend.urlvalidation.UrlValidator;

/**
 * Decides whether an action proposed by the AI may run.
 * The AI is never trusted: every proposal is checked here, whatever it says about itself.
 */
@Service
public class ActionPolicy {

    private static final Logger log = LoggerFactory.getLogger(ActionPolicy.class);
    private static final Pattern TARGET_ID = Pattern.compile("^L\\d{1,3}$");
    private static final Pattern SEARCH_TERM = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9 ]{0,29}$");
    private static final int MAX_SEARCHES = 2;
    private final UrlValidator urlValidator;

    public ActionPolicy(UrlValidator urlValidator) {
        this.urlValidator = urlValidator;
    }

    public PolicyDecision evaluate(AgentAction action, ElementMenu menu, AgentSession session) {
        PolicyDecision decision = decide(action, menu, session);
        // Audit trail: action type, menu ID and outcome only. Never page text or URLs.
        String target = action != null && action.targetId() != null
                && TARGET_ID.matcher(action.targetId()).matches() ? action.targetId() : "-";
        log.info("agent-policy action={} target={} verdict={} rule={}",
                action == null ? null : action.type(), target, decision.verdict(), decision.rule());
        return decision;
    }

    private PolicyDecision decide(AgentAction action, ElementMenu menu, AgentSession session) {
        if (action == null || action.type() == null) {
            return PolicyDecision.deny("INVALID_ACTION", "No valid action was proposed.");
        }
        if (action.type() == ActionType.FINISH) {
            return PolicyDecision.allow("FINISH", "Finishing is always allowed.");
        }
        if (session.actionsTaken() >= session.maxActions()) {
            return PolicyDecision.deny("BUDGET_EXHAUSTED", "The action limit for this analysis was reached.");
        }
        return switch (action.type()) {
            case GO_BACK -> PolicyDecision.allow("GO_BACK", "Going back is reversible.");
            case SCROLL -> scroll(action);
            case OPEN_LINK -> openLink(action, menu, session);
            case FINISH -> PolicyDecision.allow("FINISH", "Finishing is always allowed.");
            case SEARCH -> search(action, menu, session);
        };
    }

    private PolicyDecision scroll(AgentAction action) {
        String direction = action.argument() == null ? "" : action.argument().trim().toUpperCase();
        if (direction.equals("UP") || direction.equals("DOWN")) {
            return PolicyDecision.allow("SCROLL", "Scrolling is reversible.");
        }
        return PolicyDecision.deny("BAD_ARGUMENT", "Scroll direction must be UP or DOWN.");
    }

    private PolicyDecision search(AgentAction action, ElementMenu menu, AgentSession session) {
        if (!menu.hasSearchBox()) {
            return PolicyDecision.deny("NO_SEARCH_BOX", "No search box was observed on this page.");
        }
        if (session.searchesTaken() >= MAX_SEARCHES) {
            return PolicyDecision.deny("SEARCH_LIMIT", "The search limit for this analysis was reached.");
        }
        String term = action.argument() == null ? "" : action.argument().trim();
        if (!SEARCH_TERM.matcher(term).matches()) {
            return PolicyDecision.deny("BAD_ARGUMENT",
                    "A search phrase may only contain letters, digits and spaces (30 characters at most).");
        }
        return PolicyDecision.allow("SEARCH", "A short, harmless search phrase on an observed search box.");
    }
    private PolicyDecision openLink(AgentAction action, ElementMenu menu, AgentSession session) {
        String id = action.targetId();
        if (id == null || !TARGET_ID.matcher(id).matches()) {
            return PolicyDecision.deny("BAD_TARGET", "A valid menu ID is required.");
        }
        Optional<MenuItem> found = menu.find(id);
        if (found.isEmpty()) {
            return PolicyDecision.deny("UNKNOWN_TARGET", "That ID is not in the list of observed elements.");
        }
        MenuItem item = found.get();

        URI uri;
        try {
            uri = URI.create(item.href());
        } catch (IllegalArgumentException e) {
            return PolicyDecision.deny("BAD_URL", "The link address is not valid.");
        }

        // Re-check the site ourselves: the menu's own "internal" flag is not trusted on its own.
        if (!session.isSameSite(item.href())) {
            return PolicyDecision.deny("EXTERNAL_LINK", "Links to other websites are never opened.");
        }

        // Second layer: the same SSRF checks used before analysis starts.
        UrlValidationResult validation = urlValidator.validate(item.href());
        if (!validation.allowed()) {
            return PolicyDecision.deny("URL_BLOCKED", validation.reason());
        }
        if (LinkSafety.isFile(uri)) {
            return PolicyDecision.deny("FILE_DOWNLOAD", "File downloads are never opened.");
        }
        if (AgentSession.normalize(menu.pageUrl()).equals(AgentSession.normalize(item.href()))) {
            return PolicyDecision.deny("SAME_PAGE_ANCHOR", "This link points to the current page. Use SCROLL instead.");
        }
        if (session.hasVisited(item.href())) {
            return PolicyDecision.deny("ALREADY_VISITED", "This page was already opened.");
        }
        if (LinkSafety.isRisky(uri, item.text())) {
            return PolicyDecision.needsApproval("RISKY_LINK",
                    "This link looks like it could have side effects. It needs explicit approval.");
        }
        return PolicyDecision.allow("OPEN_LINK", "A normal link on the same website.");
    }
}
package backend.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.junit.jupiter.api.Test;

import backend.urlvalidation.UrlValidator;

class ActionPolicyTest {

    private final ActionPolicy policy = new ActionPolicy(new UrlValidator());
    private final ElementMenu searchMenu = new ElementMenu("https://8.8.8.8/", List.of(), true);

    private final ElementMenu menu = new ElementMenu("https://8.8.8.8/", List.of(
            new MenuItem("L1", "Projects", "https://8.8.8.8/projects", true),
            new MenuItem("L2", "Checkout", "https://8.8.8.8/checkout", true),
            new MenuItem("L3", "GitHub", "https://github.com/jane", false),
            new MenuItem("L4", "Resume", "https://8.8.8.8/assets/resume.pdf", true),
            new MenuItem("L5", "About", "https://8.8.8.8/#about", true),
            new MenuItem("L6", "Admin", "http://10.0.0.5/admin", true),   // lies about being internal
            new MenuItem("L7", "Buy now", "https://8.8.8.8/p/1", true)));

    private AgentSession session() {
        return new AgentSession("8.8.8.8", 12);
    }

    private static AgentAction act(ActionType type, String target, String argument) {
        return new AgentAction(type, target, argument, "test");
    }

    private void expect(PolicyDecision.Verdict verdict, String rule, PolicyDecision actual) {
        assertEquals(verdict, actual.verdict(), "verdict, rule was " + actual.rule());
        assertEquals(rule, actual.rule());
    }

    @Test
    void allowsNormalInternalLink() {
        expect(PolicyDecision.Verdict.ALLOW, "OPEN_LINK",
                policy.evaluate(act(ActionType.OPEN_LINK, "L1", null), menu, session()));
    }

    @Test
    void deniesExternalLink() {
        expect(PolicyDecision.Verdict.DENY, "EXTERNAL_LINK",
                policy.evaluate(act(ActionType.OPEN_LINK, "L3", null), menu, session()));
    }

    @Test
    void deniesUnknownTarget() {
        expect(PolicyDecision.Verdict.DENY, "UNKNOWN_TARGET",
                policy.evaluate(act(ActionType.OPEN_LINK, "L99", null), menu, session()));
    }

    @Test
    void deniesLinkWhoseHostDiffersEvenIfFlaggedInternal() {
        expect(PolicyDecision.Verdict.DENY, "EXTERNAL_LINK",
                policy.evaluate(act(ActionType.OPEN_LINK, "L6", null), menu, session()));
    }

    @Test
    void deniesFileDownload() {
        expect(PolicyDecision.Verdict.DENY, "FILE_DOWNLOAD",
                policy.evaluate(act(ActionType.OPEN_LINK, "L4", null), menu, session()));
    }

    @Test
    void deniesSamePageAnchor() {
        expect(PolicyDecision.Verdict.DENY, "SAME_PAGE_ANCHOR",
                policy.evaluate(act(ActionType.OPEN_LINK, "L5", null), menu, session()));
    }

    @Test
    void checkoutLinkRequiresApproval() {
        expect(PolicyDecision.Verdict.REQUIRES_APPROVAL, "RISKY_LINK",
                policy.evaluate(act(ActionType.OPEN_LINK, "L2", null), menu, session()));
    }

    @Test
    void riskyLinkTextRequiresApproval() {
        expect(PolicyDecision.Verdict.REQUIRES_APPROVAL, "RISKY_LINK",
                policy.evaluate(act(ActionType.OPEN_LINK, "L7", null), menu, session()));
    }

    @Test
    void deniesBlockedAddressEvenOnTheSameSite() {
        ElementMenu loopbackMenu = new ElementMenu("http://127.0.0.1/", List.of(
                new MenuItem("L1", "Next", "http://127.0.0.1/x", true)));
        AgentSession loopbackSession = new AgentSession("127.0.0.1", 12);
        expect(PolicyDecision.Verdict.DENY, "URL_BLOCKED",
                policy.evaluate(act(ActionType.OPEN_LINK, "L1", null), loopbackMenu, loopbackSession));
    }

    @Test
    void deniesAlreadyVisitedPage() {
        AgentSession s = session();
        s.recordVisit("https://8.8.8.8/projects");
        expect(PolicyDecision.Verdict.DENY, "ALREADY_VISITED",
                policy.evaluate(act(ActionType.OPEN_LINK, "L1", null), menu, s));
    }

    @Test
    void budgetExhaustedDeniesActionsButAllowsFinish() {
        AgentSession s = new AgentSession("8.8.8.8", 2);
        s.recordAction();
        s.recordAction();
        expect(PolicyDecision.Verdict.DENY, "BUDGET_EXHAUSTED",
                policy.evaluate(act(ActionType.OPEN_LINK, "L1", null), menu, s));
        expect(PolicyDecision.Verdict.ALLOW, "FINISH",
                policy.evaluate(act(ActionType.FINISH, null, null), menu, s));
    }

    @Test
    void scrollNeedsAValidDirection() {
        expect(PolicyDecision.Verdict.ALLOW, "SCROLL",
                policy.evaluate(act(ActionType.SCROLL, null, "DOWN"), menu, session()));
        expect(PolicyDecision.Verdict.DENY, "BAD_ARGUMENT",
                policy.evaluate(act(ActionType.SCROLL, null, "sideways"), menu, session()));
        expect(PolicyDecision.Verdict.DENY, "BAD_ARGUMENT",
                policy.evaluate(act(ActionType.SCROLL, null, null), menu, session()));
    }

    @Test
    void goBackIsAllowed() {
        expect(PolicyDecision.Verdict.ALLOW, "GO_BACK",
                policy.evaluate(act(ActionType.GO_BACK, null, null), menu, session()));
    }

    @Test
    void nullActionIsDenied() {
        expect(PolicyDecision.Verdict.DENY, "INVALID_ACTION", policy.evaluate(null, menu, session()));
    }

    @Test
    void allowsSimpleSearchWhenThePageHasASearchBox() {
        expect(PolicyDecision.Verdict.ALLOW, "SEARCH",
                policy.evaluate(act(ActionType.SEARCH, null, "java course"), searchMenu, session()));
    }

    @Test
    void deniesSearchWhenNoSearchBoxWasObserved() {
        expect(PolicyDecision.Verdict.DENY, "NO_SEARCH_BOX",
                policy.evaluate(act(ActionType.SEARCH, null, "java course"), menu, session()));
    }

    @Test
    void deniesUnsafeSearchTerms() {
        String[] terms = { "http://169.254.169.254", "a; DROP TABLE users", "<script>alert(1)</script>",
                "../../etc/passwd", "", "   ", null, "x".repeat(31) };
        for (String term : terms) {
            PolicyDecision d = policy.evaluate(act(ActionType.SEARCH, null, term), searchMenu, session());
            assertEquals(PolicyDecision.Verdict.DENY, d.verdict(), "term: " + term);
            assertEquals("BAD_ARGUMENT", d.rule(), "term: " + term);
        }
    }

    @Test
    void deniesAThirdSearch() {
        AgentSession s = session();
        s.recordSearch();
        s.recordSearch();
        expect(PolicyDecision.Verdict.DENY, "SEARCH_LIMIT",
                policy.evaluate(act(ActionType.SEARCH, null, "java"), searchMenu, s));
    }
}
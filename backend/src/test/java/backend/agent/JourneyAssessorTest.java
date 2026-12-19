package backend.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import backend.browser.LinkInfo;
import backend.browser.PageInfo;

class JourneyAssessorTest {

    private final JourneyAssessor assessor = new JourneyAssessor();

    private static JourneyStep step(int n, String action, String verdict, String outcome) {
        return new JourneyStep(n, action, null, null, null, "r", verdict, "RULE", outcome,
                "https://8.8.8.8/", "Home", "s.png", "2026-12-17T00:00:00Z");
    }

    private static PageInfo page(String url, Integer status, List<LinkInfo> links) {
        return new PageInfo(url, "T", status, "p.png", "", "en", List.of(), List.of(), links,
                List.of(), List.of(), 0, 0, false, "");
    }

    private static final List<JourneyStep> OK_STEPS = List.of(
            step(1, "SCROLL", "ALLOW", "Scrolled the page."),
            step(2, "FINISH", "ALLOW", "The AI finished the journey."));

    @Test
    void finishedWithEffectiveActionsIsCompleted() {
        JourneyAssessment a = assessor.assess("FINISHED", OK_STEPS, List.of(page("https://8.8.8.8/", 200, List.of())));
        assertEquals("COMPLETED", a.status());
        assertEquals(1, a.effectiveSteps());
        assertEquals(1, a.pagesInspected());
    }

    @Test
    void finishingWithoutAnyWorkingActionIsIncomplete() {
        List<JourneyStep> steps = List.of(
                step(1, "OPEN_LINK", "DENY", "Refused: external"),
                step(2, "FINISH", "ALLOW", "The AI finished the journey."));
        JourneyAssessment a = assessor.assess("FINISHED", steps, List.of(page("https://8.8.8.8/", 200, List.of())));
        assertEquals("INCOMPLETE", a.status());
        assertEquals(1, a.refusedSteps());
    }

    @Test
    void failedActionMakesItPartialAndCreatesEvidence() {
        List<JourneyStep> steps = List.of(
                step(1, "SCROLL", "ALLOW", "Scrolled the page."),
                step(2, "GO_BACK", "ALLOW", "Failed: There is no previous page to go back to."),
                step(3, "FINISH", "ALLOW", "The AI finished the journey."));
        JourneyAssessment a = assessor.assess("FINISHED", steps, List.of(page("https://8.8.8.8/", 200, List.of())));
        assertEquals("PARTIAL", a.status());
        assertEquals(1, a.findings().size());
        assertEquals("FAILED_ACTION", a.findings().get(0).type());
        assertEquals(2, a.findings().get(0).stepNumber());
        assertEquals("s.png", a.findings().get(0).screenshotFile());
    }

    @Test
    void stoppedEarlyDependsOnWhetherAnythingWorked() {
        PageInfo p = page("https://8.8.8.8/", 200, List.of());
        assertEquals("INCOMPLETE", assessor.assess("AI_ERROR",
                List.of(step(1, "SCROLL", "ALLOW", "Scrolled the page.")), List.of(p)).status());
        assertEquals("FAILED", assessor.assess("AI_ERROR", List.of(), List.of(p)).status());
    }

    @Test
    void errorStatusPageBecomesAFinding() {
        PageInfo broken = page("https://8.8.8.8/missing", 404, List.of());
        JourneyAssessment a = assessor.assess("FINISHED", OK_STEPS, List.of(broken));
        assertTrue(a.findings().stream().anyMatch(f -> f.type().equals("HTTP_ERROR_PAGE")));
        assertEquals("p.png", a.findings().get(0).screenshotFile());
    }

    @Test
    void reportsWhatWasNotTested() {
        PageInfo home = page("https://8.8.8.8/", 200, List.of(
                new LinkInfo("Projects", "https://8.8.8.8/projects", true),
                new LinkInfo("About", "https://8.8.8.8/#about", true),
                new LinkInfo("Resume", "https://8.8.8.8/resume.pdf", true),
                new LinkInfo("Checkout", "https://8.8.8.8/checkout", true),
                new LinkInfo("GitHub", "https://github.com/jane", false)));
        JourneyAssessment a = assessor.assess("FINISHED", OK_STEPS, List.of(home));

        assertEquals(1, a.pagesInspected());
        assertEquals(2, a.internalPagesDiscovered());   // home + /projects
        String all = String.join(" ", a.notTested());
        assertTrue(all.contains("1 other internal page"));
        assertTrue(all.contains("github.com"));
        assertTrue(all.contains("file link"));
        assertTrue(all.contains("side effects"));
        assertFalse(a.summary().isBlank());
    }
}
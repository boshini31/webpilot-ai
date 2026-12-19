package backend.agent;

import java.net.URI;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Service;

import backend.browser.LinkInfo;
import backend.browser.LinkSafety;
import backend.browser.PageInfo;

/**
 * Judges how a journey went, using only recorded steps and observed pages.
 * Plain rules, no AI: nothing here can be invented.
 */
@Service
public class JourneyAssessor {

    public JourneyAssessment assess(String outcome, List<JourneyStep> steps, List<PageInfo> visited) {
        int effective = 0;
        int refused = 0;
        int approval = 0;
        int failed = 0;
        int rejected = 0;
        List<JourneyFinding> findings = new ArrayList<>();

        for (JourneyStep s : steps) {
            String verdict = s.verdict() == null ? "" : s.verdict();
            String result = s.outcome() == null ? "" : s.outcome();

            if ("ALLOW".equals(verdict)) {
                if ("FINISH".equals(s.action())) {
                    continue;
                }
                if (result.startsWith("Failed")) {
                    failed++;
                    findings.add(new JourneyFinding("FAILED_ACTION", "An interaction could not be completed",
                            "Step " + s.number() + " (" + s.action()
                                    + (s.targetText() == null ? "" : " '" + s.targetText() + "'") + "): " + result,
                            s.number(), s.pageUrl(), s.screenshotFile()));
                } else if (!result.startsWith("Skipped")) {
                    effective++;
                }
            } else if ("DENY".equals(verdict)) {
                refused++;
            } else if ("REQUIRES_APPROVAL".equals(verdict)) {
                approval++;
            } else if ("REJECTED".equals(verdict)) {
                rejected++;
            }
        }

        // Pages that loaded but answered with an error status (for example a broken link).
        Set<String> reported = new HashSet<>();
        for (PageInfo p : visited) {
            if (p.statusCode() != null && p.statusCode() >= 400 && reported.add(p.url())) {
                int step = steps.stream().filter(s -> p.url().equals(s.pageUrl()))
                        .mapToInt(JourneyStep::number).findFirst().orElse(0);
                findings.add(new JourneyFinding("HTTP_ERROR_PAGE", "A page answered with an error",
                        "The page responded with HTTP status " + p.statusCode() + ".",
                        step, p.url(), p.screenshotFile()));
            }
        }

        // Coverage and what was not tested, from the links the browser actually observed.
        Set<String> inspected = new LinkedHashSet<>();
        Set<String> discovered = new LinkedHashSet<>();
        Set<String> externalHosts = new LinkedHashSet<>();
        Set<String> fileLinks = new LinkedHashSet<>();
        Set<String> riskyLinks = new LinkedHashSet<>();
        for (PageInfo p : visited) {
            inspected.add(AgentSession.normalize(p.url()));
            discovered.add(AgentSession.normalize(p.url()));
            for (LinkInfo link : p.links()) {
                URI uri;
                try {
                    uri = URI.create(link.href());
                } catch (IllegalArgumentException e) {
                    continue;
                }
                if (!link.internal()) {
                    if (uri.getHost() != null) {
                        externalHosts.add(uri.getHost());
                    }
                } else if (LinkSafety.isFile(uri)) {
                    fileLinks.add(link.href());
                } else if (LinkSafety.isRisky(uri, link.text())) {
                    riskyLinks.add(link.href());
                } else {
                    discovered.add(AgentSession.normalize(link.href()));
                }
            }
        }

        List<String> notTested = new ArrayList<>();
        int unopened = discovered.size() - inspected.size();
        if (unopened > 0) {
            notTested.add(unopened + " other internal page(s) were discovered but not opened.");
        }
        if (!externalHosts.isEmpty()) {
            notTested.add(externalHosts.size() + " external site(s) are linked and were never visited: "
                    + String.join(", ", externalHosts.stream().limit(5).map(h -> clip(h, 60)).toList())
                    + (externalHosts.size() > 5 ? ", ..." : "") + ".");
        }
        if (!fileLinks.isEmpty()) {
            notTested.add(fileLinks.size() + " file link(s) were not opened (downloads are never opened).");
        }
        if (!riskyLinks.isEmpty()) {
            notTested.add(riskyLinks.size()
                    + " link(s) look like they could have side effects and were not opened without approval.");
        }
                boolean searched = steps.stream().anyMatch(s -> "SEARCH".equals(s.action())
                && "ALLOW".equals(s.verdict()) && s.outcome() != null && !s.outcome().startsWith("Failed"));
        notTested.add(searched ? "Filters and forms are not tested yet."
                : "Search boxes, filters and forms are not tested yet.");

        String status;
        if ("FINISHED".equals(outcome)) {
            status = effective == 0 ? "INCOMPLETE" : (failed == 0 ? "COMPLETED" : "PARTIAL");
        } else {
            status = effective > 0 ? "INCOMPLETE" : "FAILED";
        }

        String summary = ("FINISHED".equals(outcome)
                ? "The agent finished the journey after " + effective + " effective action(s)."
                : "The journey stopped early (" + outcome + ") after " + effective + " effective action(s).")
                + " " + refused + " refused, " + approval + " needed approval, " + failed + " failed."
                + " Inspected " + inspected.size() + " of " + discovered.size()
                + " internal page(s) discovered. This status describes how the journey ran,"
                + " not how good the website is.";

        return new JourneyAssessment(status, summary, inspected.size(), discovered.size(),
                effective, refused, approval, failed, rejected,
                List.copyOf(findings), List.copyOf(notTested));
    }

    private static String clip(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max);
    }
}
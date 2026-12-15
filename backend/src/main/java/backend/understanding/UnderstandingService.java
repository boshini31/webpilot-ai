package backend.understanding;

import java.net.URI;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;

import backend.browser.LinkInfo;
import backend.browser.PageInfo;

/**
 * Rule-based understanding of a website from observed page data.
 * All page text is untrusted: it is only matched against keywords, never obeyed.
 */
@Service
public class UnderstandingService {

    private record Rule(String keyword, int weight) {
    }

    private static final class Score {
        int total;
        final List<String> signals = new ArrayList<>();
    }

    private static final Map<SiteCategory, List<Rule>> RULES = new EnumMap<>(SiteCategory.class);
    private static final Pattern FILE_LINK = Pattern.compile("(?i)\\.(pdf|zip|rar|docx?|xlsx?|pptx?)$");
    private static final List<String> ACTION_WORDS = List.of(
            "contact", "connect", "buy", "add to cart", "sign up", "log in", "get started", "download",
            "resume", "search", "subscribe", "book", "reserve", "enroll", "order", "demo", "apply");

    static {
        RULES.put(SiteCategory.PORTFOLIO, rules(
                "portfolio:3;resume:3;projects:2;skills:2;about me:2;my work:2;contact me:2;"
                        + "software engineer:1;github.com:1;linkedin.com:1"));
        RULES.put(SiteCategory.ECOMMERCE, rules(
                "add to cart:3;cart:2;checkout:2;shop:2;products:2;buy:2;wishlist:2;free shipping:2;price:1;sale:1"));
        RULES.put(SiteCategory.BOOKSTORE, rules(
                "books:3;isbn:3;author:2;novel:2;genre:2;bestseller:2;paperback:2;publisher:1"));
        RULES.put(SiteCategory.EDUCATIONAL, rules(
                "courses:3;syllabus:3;instructor:3;enroll:3;course:2;lesson:2;curriculum:2;certificate:2;"
                        + "students:2;learn:1;tutorial:1"));
        RULES.put(SiteCategory.SAAS, rules(
                "free trial:3;pricing:2;get started:2;integrations:2;demo:2;per month:2;features:1;"
                        + "dashboard:1;sign up:1;log in:1;api:1"));
        RULES.put(SiteCategory.RESTAURANT, rules(
                "menu:3;reservations:3;reserve a table:3;opening hours:2;dishes:2;chef:2;order online:2;cuisine:2"));
        RULES.put(SiteCategory.TRAVEL, rules(
                "flights:3;hotels:3;destinations:2;itinerary:2;check-in:2;tours:2;packages:1;book now:1"));
        RULES.put(SiteCategory.NEWS, rules(
                "latest news:3;breaking:3;headlines:2;editorial:2;opinion:2;politics:1;newsletter:1;subscribe:1"));
        RULES.put(SiteCategory.SERVICE_MARKETPLACE, rules(
                "find a professional:3;freelancer:3;get quotes:3;book a service:3;hire:2;post a job:2;providers:2;services:1"));
    }

    // ------------------------------------------------------------------ main entry point

    public WebsiteUnderstanding analyze(String startUrl, List<PageInfo> pages) {
        Map<String, String> fields = buildFields(pages);

        Map<SiteCategory, Score> scores = new EnumMap<>(SiteCategory.class);
        for (Map.Entry<SiteCategory, List<Rule>> entry : RULES.entrySet()) {
            scores.put(entry.getKey(), score(entry.getValue(), fields));
        }

        // A bookstore must also look like a shop, otherwise it may just be a blog about books.
        Score book = scores.get(SiteCategory.BOOKSTORE);
        if (book.total > 0 && scores.get(SiteCategory.ECOMMERCE).total < 3) {
            book.total = book.total / 2;
            book.signals.add("Bookstore score halved: no clear shopping signals were found");
        }

        List<Map.Entry<SiteCategory, Score>> ranked = scores.entrySet().stream()
                .sorted((a, b) -> Integer.compare(b.getValue().total, a.getValue().total))
                .toList();

        Score top = ranked.get(0).getValue();
        int second = ranked.get(1).getValue().total;

        SiteCategory category;
        Confidence confidence;
        if (top.total < 4) {
            category = SiteCategory.UNKNOWN;
            confidence = Confidence.LOW;
        } else {
            category = ranked.get(0).getKey();
            if (top.total >= 10 && top.total >= second * 1.5) {
                confidence = Confidence.HIGH;
            } else if (top.total >= 6) {
                confidence = Confidence.MEDIUM;
            } else {
                confidence = Confidence.LOW;
            }
        }

        List<String> signals = category == SiteCategory.UNKNOWN
                ? List.of("No category reached the minimum evidence score")
                : top.signals.stream().limit(10).toList();

        int skip = category == SiteCategory.UNKNOWN ? 0 : 1;
        List<String> alternatives = ranked.stream()
                .skip(skip)
                .filter(e -> e.getValue().total > 0)
                .limit(2)
                .map(e -> e.getKey() + " (score " + e.getValue().total + ")")
                .toList();

        PageInfo home = pages.get(0);
        String description = home.metaDescription().isBlank() ? home.title() : home.metaDescription();

        return new WebsiteUnderstanding(
                startUrl,
                pages.size(),
                home.title(),
                description,
                category,
                confidence,
                signals,
                alternatives,
                audienceFor(category),
                primaryActions(pages),
                buildStructure(pages),
                personasFor(category),
                limitations(pages, category));
    }

    // ------------------------------------------------------------------ category scoring

    private static List<Rule> rules(String spec) {
        List<Rule> list = new ArrayList<>();
        for (String part : spec.split(";")) {
            int i = part.lastIndexOf(':');
            list.add(new Rule(part.substring(0, i).trim(), Integer.parseInt(part.substring(i + 1).trim())));
        }
        return list;
    }

    private Map<String, String> buildFields(List<PageInfo> pages) {
        Map<String, StringBuilder> raw = new LinkedHashMap<>();
        for (String name : List.of("title/description", "headings", "navigation", "buttons",
                "link text", "link addresses", "page text")) {
            raw.put(name, new StringBuilder());
        }
        for (PageInfo p : pages) {
            raw.get("title/description").append(p.title()).append(' ').append(p.metaDescription()).append(' ');
            p.headings().forEach(h -> raw.get("headings").append(h).append(' '));
            p.navItems().forEach(n -> raw.get("navigation").append(n).append(' '));
            p.buttons().forEach(b -> raw.get("buttons").append(b).append(' '));
            for (LinkInfo l : p.links()) {
                raw.get("link text").append(l.text()).append(' ');
                raw.get("link addresses").append(l.href()).append(' ');
            }
            raw.get("page text").append(p.textSample()).append(' ');
        }
        Map<String, String> fields = new LinkedHashMap<>();
        raw.forEach((k, v) -> fields.put(k, v.toString().toLowerCase()));
        return fields;
    }

    private Score score(List<Rule> rules, Map<String, String> fields) {
        Score s = new Score();
        for (Rule rule : rules) {
            // keyword must start at a word boundary, so "books" matches "Books" but not "notebooks"
            Pattern p = Pattern.compile("(?<![a-z0-9])" + Pattern.quote(rule.keyword()));
            for (Map.Entry<String, String> field : fields.entrySet()) {
                if (p.matcher(field.getValue()).find()) {
                    s.total += rule.weight();
                    s.signals.add("'" + rule.keyword() + "' found in " + field.getKey()
                            + " (+" + rule.weight() + ")");
                    break; // each keyword counts once
                }
            }
        }
        return s;
    }

    // ------------------------------------------------------------------ structure map

    private StructureNode buildStructure(List<PageInfo> pages) {
        PageInfo home = pages.get(0);
        List<StructureNode> groups = new ArrayList<>();

        Set<String> navTexts = home.navItems().stream()
                .map(s -> s.toLowerCase().trim()).collect(Collectors.toSet());
        Set<String> inspectedUrls = pages.stream()
                .map(p -> normalize(p.url())).collect(Collectors.toSet());
        String homeKey = normalize(home.url());

        // Navigation
        List<StructureNode> nav = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (LinkInfo link : home.links()) {
            if (nav.size() >= 15) {
                break;
            }
            if (!link.internal() || link.text().isBlank()) {
                continue;
            }
            boolean inNav = navTexts.isEmpty() || navTexts.contains(link.text().toLowerCase().trim());
            if (!inNav || !seen.add(link.href())) {
                continue;
            }
            String key = normalize(link.href());
            boolean sameDocument = key.equals(homeKey);
            boolean isFile = FILE_LINK.matcher(key).find();
            String type = isFile ? "FILE" : (sameDocument ? "SECTION" : "PAGE");
            boolean inspected = !isFile && (sameDocument || inspectedUrls.contains(key));
            nav.add(new StructureNode(link.text(), type, link.href(), inspected, new ArrayList<>()));
        }
        addGroup(groups, "Navigation", "GROUP", nav);

        // Sections on the home page, from H2 headings
        List<StructureNode> sections = new ArrayList<>();
        for (String heading : home.headings()) {
            if (sections.size() >= 15) {
                break;
            }
            if (heading.startsWith("H2: ")) {
                sections.add(new StructureNode(heading.substring(4), "HEADING", null, true, new ArrayList<>()));
            }
        }
        addGroup(groups, "Sections on the home page (H2 headings)", "GROUP", sections);

        // Features
        List<StructureNode> features = new ArrayList<>();
        boolean search = pages.stream().anyMatch(PageInfo::hasSearchBox);
        if (search) {
            features.add(new StructureNode("Search box", "FEATURE", null, true, new ArrayList<>()));
        }
        int formCount = pages.stream().mapToInt(p -> p.forms().size()).sum();
        if (formCount > 0) {
            features.add(new StructureNode(formCount + " form(s) found", "FEATURE", null, true, new ArrayList<>()));
        }
        boolean password = pages.stream().anyMatch(p -> p.forms().stream().anyMatch(f -> f.hasPasswordField()));
        if (password) {
            features.add(new StructureNode("Form with a password field (login or sign-up)", "FEATURE",
                    null, true, new ArrayList<>()));
        }
        addGroup(groups, "Features detected", "GROUP", features);

        // External links
        Set<String> hosts = new LinkedHashSet<>();
        for (PageInfo p : pages) {
            for (LinkInfo l : p.links()) {
                if (!l.internal()) {
                    try {
                        String host = URI.create(l.href()).getHost();
                        if (host != null) {
                            hosts.add(host);
                        }
                    } catch (IllegalArgumentException ignored) {
                        // skip malformed link
                    }
                }
            }
        }
        List<StructureNode> external = hosts.stream().limit(8)
                .map(h -> new StructureNode(h, "EXTERNAL", null, false, new ArrayList<>()))
                .collect(Collectors.toCollection(ArrayList::new));
        addGroup(groups, "External sites linked (not visited)", "GROUP", external);

        String label = home.title().isBlank() ? home.url() : home.title();
        return new StructureNode(label, "PAGE", home.url(), true, groups);
    }

    private void addGroup(List<StructureNode> groups, String label, String type, List<StructureNode> children) {
        if (!children.isEmpty()) {
            groups.add(new StructureNode(label, type, null, true, children));
        }
    }

    private String normalize(String url) {
        int hash = url.indexOf('#');
        String s = hash >= 0 ? url.substring(0, hash) : url;
        return s.endsWith("/") ? s.substring(0, s.length() - 1) : s;
    }

    // ------------------------------------------------------------------ actions, audience, personas

    private List<String> primaryActions(List<PageInfo> pages) {
        Set<String> found = new LinkedHashSet<>();
        Set<String> lower = new HashSet<>();
        for (PageInfo p : pages) {
            List<String> texts = new ArrayList<>(p.buttons());
            p.links().forEach(l -> texts.add(l.text()));
            for (String t : texts) {
                String lt = t.toLowerCase();
                if (!t.isBlank() && ACTION_WORDS.stream().anyMatch(lt::contains) && lower.add(lt)) {
                    found.add(t);
                }
            }
        }
        return found.stream().limit(8).toList();
    }

    private String audienceFor(SiteCategory c) {
        return switch (c) {
            case PORTFOLIO -> "Recruiters, hiring managers and potential clients evaluating this person's work";
            case ECOMMERCE -> "Shoppers looking to find and buy products";
            case BOOKSTORE -> "Readers looking for a specific book or something new to read";
            case EDUCATIONAL -> "Students and learners comparing courses";
            case SAAS -> "Teams or individuals evaluating a software product";
            case RESTAURANT -> "Diners checking the menu, hours and reservations";
            case TRAVEL -> "Travellers planning and booking trips";
            case NEWS -> "Readers following current stories";
            case SERVICE_MARKETPLACE -> "People looking for a service provider, and providers looking for work";
            case UNKNOWN -> "Could not be determined from the inspected pages";
        };
    }

    private List<Persona> personasFor(SiteCategory c) {
        return switch (c) {
            case PORTFOLIO -> List.of(
                    persona("Recruiter", "Screening candidates quickly between meetings",
                            "Decide in two minutes whether to contact this person",
                            "Read the introduction", "Open the projects section", "Find the resume",
                            "Find contact details"),
                    persona("Potential client", "Looking for someone to build a product",
                            "Judge whether the work is relevant and how to hire",
                            "Scan featured projects", "Open a project demo or repository",
                            "Find a way to get in touch"));
            case BOOKSTORE -> List.of(
                    persona("Novel buyer", "A customer visiting an online bookstore to purchase a novel",
                            "Find and evaluate a book worth buying",
                            "Visit homepage", "Explore categories", "Search for a book", "Open a book",
                            "Read description and price", "Check availability", "Look for similar books",
                            "Inspect the cart (no order is placed)"));
            case ECOMMERCE -> List.of(
                    persona("Online shopper", "Wants a specific product at a fair price",
                            "Find a product and judge whether to buy it",
                            "Visit homepage", "Browse categories", "Search for a product",
                            "Open product details", "Check price and availability",
                            "Inspect the cart (no order is placed)"));
            case EDUCATIONAL -> List.of(
                    persona("Student", "A student looking for a programming course",
                            "Pick a course and understand how to enrol",
                            "Visit homepage", "Explore courses", "Search for a course", "Open course details",
                            "Check syllabus and pricing", "Look for instructor information",
                            "Review the enrolment steps (no payment is made)"));
            case SAAS -> List.of(
                    persona("Evaluating buyer", "Comparing tools for a team",
                            "Understand what the product does, what it costs and how to try it",
                            "Read the headline", "Check features", "Open pricing", "Find the demo or trial"));
            case RESTAURANT -> List.of(
                    persona("Hungry diner", "Wants to eat out tonight",
                            "Check the menu, hours and how to reserve",
                            "Open the menu", "Find opening hours", "Find the location", "Find how to reserve"));
            case TRAVEL -> List.of(
                    persona("Trip planner", "Planning a holiday",
                            "Find options and understand the booking steps",
                            "Search a destination", "Compare options", "Open details", "Review booking steps"));
            case NEWS -> List.of(
                    persona("Reader", "Catching up on the day's stories",
                            "Find and read a story quickly",
                            "Scan headlines", "Open a story", "Browse a section", "Find the newsletter option"));
            case SERVICE_MARKETPLACE -> List.of(
                    persona("Service seeker", "Needs a professional for a task",
                            "Find a suitable provider and understand how to book",
                            "Search for a service", "Compare providers", "Open a profile",
                            "Review the booking steps"));
            case UNKNOWN -> List.of(
                    persona("First-time visitor", "Arrives without prior knowledge of the site",
                            "Understand what the site offers and what to do next",
                            "Read the homepage", "Use the main navigation", "Find the main call to action"));
        };
    }

    private Persona persona(String name, String description, String goal, String... steps) {
        return new Persona(name, description + " (template persona)", goal, List.of(steps));
    }

    private List<String> limitations(List<PageInfo> pages, SiteCategory category) {
        List<String> list = new ArrayList<>();
        list.add("Category and audience are inferred from keywords on " + pages.size()
                + " inspected page(s). Phase 5 adds AI refinement.");
        list.add("Keyword rules are English only.");
        list.add("Personas are templates for the inferred category, not observed behaviour.");
        if (pages.size() == 1) {
            list.add("Only one page was inspected, so the structure map covers the home page only.");
        }
        if (category == SiteCategory.UNKNOWN) {
            list.add("There was not enough evidence to name a category.");
        }
        return list;
    }
}
package backend.browser;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.PlaywrightException;
import com.microsoft.playwright.Response;
import com.microsoft.playwright.options.Proxy;
import com.microsoft.playwright.options.ServiceWorkerPolicy;
import com.microsoft.playwright.options.WaitUntilState;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.options.LoadState;
import backend.urlvalidation.UrlValidator;

@Service
public class BrowserService {

    private static final Logger log = LoggerFactory.getLogger(BrowserService.class);

    private static final int MAX_LIST_SIZE = 50;
    private static final int MAX_TEXT_LENGTH = 200;
    private static final int MAX_PAGES_LIMIT = 5;
    private static final int MAX_QUEUE_SIZE = 50;
    private static final Duration EXPLORE_BUDGET = Duration.ofSeconds(90);

    

    // Runs inside the page. Returns plain data only; we never execute anything we read.
    private static final String EXTRACT_SCRIPT = """
            () => {
              const clean = (s) => (s || '').replace(/\\s+/g, ' ').trim().slice(0, 150);
              const take = (arr, n) => arr.slice(0, n);

              const headings = take([...document.querySelectorAll('h1,h2,h3')]
                .map(e => e.tagName + ': ' + clean(e.innerText))
                .filter(h => h.length > 4), 30);

              const links = take([...document.querySelectorAll('a[href]')]
                .map(a => ({ text: clean(a.innerText || a.getAttribute('aria-label') || a.title), href: a.href }))
                .filter(l => l.href.startsWith('http')), 100);

              const forms = take([...document.querySelectorAll('form')].map(f => ({
                action: f.action || '',
                method: (f.method || 'get').toLowerCase(),
                fields: take([...f.querySelectorAll('input,select,textarea')]
                  .filter(i => i.type !== 'hidden')
                  .map(i => (i.type || i.tagName.toLowerCase()) + ':' +
                       clean(i.getAttribute('aria-label') || i.placeholder || i.name || '')), 20),
                hasPassword: !!f.querySelector('input[type=password]')
              })), 10);

              const buttons = take([...document.querySelectorAll('button,[role=button],input[type=submit]')]
                .map(b => clean(b.innerText || b.value || b.getAttribute('aria-label')))
                .filter(Boolean), 30);

              const navItems = take([...document.querySelectorAll('nav a, header a')]
                .map(a => clean(a.innerText)).filter(Boolean), 30);

              const imgs = [...document.images];
              const metaEl = document.querySelector('meta[name=description]');

              return {
                metaDescription: clean(metaEl ? metaEl.content : ''),
                language: document.documentElement.lang || '',
                headings, links, forms, buttons, navItems,
                imageCount: imgs.length,
                imagesMissingAlt: imgs.filter(i => !i.hasAttribute('alt')).length,
                hasSearchBox: !!document.querySelector(
                  'input[type=search], [role=search], input[name*=search i], input[placeholder*=search i]'),
                textSample: clean((document.body ? document.body.innerText : '').slice(0, 600))
              };
            }
            """;

        // The AI never supplies a selector: the search box is found with these fixed ones.
    private static final String SEARCH_BOX_SELECTOR =
            "input[type=search]:visible, [role=search] input:visible, input[name*='search' i]:visible, "
                    + "input[placeholder*='search' i]:visible, input[aria-label*='search' i]:visible";

    // Runs on the found element. Anything other than "ok" means: do not type here.
    private static final String CHECK_SEARCH_BOX_SCRIPT = """
            el => {
              const t = (el.type || 'text').toLowerCase();
              if (['password','email','tel','number','file','hidden'].includes(t)) return 'bad-type';
              const f = el.form;
              if (f) {
                if (f.querySelector('input[type=password]')) return 'login-form';
                if ((f.method || 'get').toLowerCase() !== 'get') return 'not-get';
              }
              return 'ok';
            }
            """;
    // Resource limit: at most 2 browsers open at the same time.
    private final Semaphore slots = new Semaphore(2);

    private final UrlValidator urlValidator;
    private final Path screenshotDir;
    private final String wsEndpoint;
    private final String proxyServer;

    public BrowserService(UrlValidator urlValidator,
                          @Value("${webpilot.screenshot-dir}") String screenshotDir,
                          @Value("${webpilot.browser.ws-endpoint:}") String wsEndpoint,
                          @Value("${webpilot.browser.proxy:}") String proxyServer) {
        this.urlValidator = urlValidator;
        this.screenshotDir = Path.of(screenshotDir).toAbsolutePath().normalize();
        this.wsEndpoint = wsEndpoint;
        this.proxyServer = proxyServer;
    }

    // ---------------------------------------------------------------- snapshot (Part A)

    public SnapshotResult snapshot(String safeUrl) {
        if (!slots.tryAcquire()) {
            return SnapshotResult.failed("The server is busy. Please try again in a moment.");
        }
        try {
            return openAndCapture(safeUrl);
        } finally {
            slots.release();
        }
    }

    private SnapshotResult openAndCapture(String safeUrl) {
        List<String> blocked = Collections.synchronizedList(new ArrayList<>());
        List<String> consoleErrors = Collections.synchronizedList(new ArrayList<>());

        try (Playwright playwright = Playwright.create();
             Browser browser = openBrowser(playwright);
             BrowserContext context = browser.newContext(contextOptions())) {

            installSecurityGate(context, blocked);
            Page page = newConfiguredPage(context, consoleErrors);

            Response response = page.navigate(safeUrl,
                    new Page.NavigateOptions().setWaitUntil(WaitUntilState.LOAD));

            String fileName = saveScreenshot(page);

            return new SnapshotResult(
                    true,
                    page.url(),
                    truncate(page.title()),
                    response != null ? response.status() : null,
                    fileName,
                    List.copyOf(blocked),
                    List.copyOf(consoleErrors),
                    null);

        } catch (PlaywrightException e) {
            log.warn("Browser failure while opening {}: {}", safeUrl, e.getMessage());
            return SnapshotResult.failed("The browser could not open this website.");
        } catch (IOException e) {
            log.error("Could not save screenshot", e);
            return SnapshotResult.failed("The screenshot could not be saved.");
        }
    }

    // ---------------------------------------------------------------- explore (Part C)

    public ExplorationResult explore(String safeUrl, int maxPages) {
        if (!slots.tryAcquire()) {
            return ExplorationResult.failed("The server is busy. Please try again in a moment.");
        }
        try {
            return doExplore(safeUrl, Math.max(1, Math.min(maxPages, MAX_PAGES_LIMIT)));
        } finally {
            slots.release();
        }
    }

    private ExplorationResult doExplore(String startUrl, int maxPages) {
        List<String> blocked = Collections.synchronizedList(new ArrayList<>());
        List<String> consoleErrors = Collections.synchronizedList(new ArrayList<>());
        List<PageInfo> pages = new ArrayList<>();
        List<String> skipped = new ArrayList<>();
        Instant deadline = Instant.now().plus(EXPLORE_BUDGET);

        try (Playwright playwright = Playwright.create();
             Browser browser = openBrowser(playwright);
             BrowserContext context = browser.newContext(contextOptions())) {

            installSecurityGate(context, blocked);
            Page page = newConfiguredPage(context, consoleErrors);

            String siteHost = URI.create(startUrl).getHost();
            Deque<String> queue = new ArrayDeque<>();
            Set<String> seen = new HashSet<>();
            queue.add(startUrl);
            seen.add(normalizeKey(startUrl));

            while (!queue.isEmpty() && pages.size() < maxPages && Instant.now().isBefore(deadline)) {
                String next = queue.poll();
                PageInfo info;
                try {
                    info = visit(page, next, siteHost);
                } catch (PlaywrightException e) {
                    log.warn("Could not open {}: {}", next, e.getMessage());
                    skipped.add(next + " (could not be opened)");
                    continue;
                }
                if (info == null) {
                    skipped.add(next + " (redirected to another website)");
                    continue;
                }
                pages.add(info);

                for (LinkInfo link : info.links()) {
                    if (link.internal()
                            && isSafeToVisit(link.href())
                            && queue.size() < MAX_QUEUE_SIZE
                            && seen.add(normalizeKey(link.href()))) {
                        queue.add(link.href());
                    }
                }
            }

            if (pages.isEmpty()) {
                return ExplorationResult.failed("The browser could not open this website.");
            }
            return new ExplorationResult(true, startUrl, List.copyOf(pages), List.copyOf(skipped),
                    List.copyOf(blocked), List.copyOf(consoleErrors), null);

        } catch (PlaywrightException e) {
            log.warn("Browser failure while exploring {}: {}", startUrl, e.getMessage());
            return ExplorationResult.failed("The browser could not open this website.");
        } catch (IOException e) {
            log.error("Could not save screenshot", e);
            return ExplorationResult.failed("The screenshot could not be saved.");
        }
    }

    /** Opens one page by URL (never by clicking) and extracts what a visitor could see. */
       private PageInfo visit(Page page, String url, String siteHost) throws IOException {
        Response response = page.navigate(url, new Page.NavigateOptions().setWaitUntil(WaitUntilState.LOAD));
        return extractCurrent(page, response, siteHost);
    }

    /** Reads the page the browser is on right now. Returns null if it left the site under test. */
    private PageInfo extractCurrent(Page page, Response response, String siteHost) throws IOException {
        String finalUrl = page.url();
        if (!sameSite(finalUrl, siteHost)) {
            return null; // redirected away from the site under test: do not inspect it
        }

        String fileName = saveScreenshot(page);

        @SuppressWarnings("unchecked")
        Map<String, Object> data = (Map<String, Object>) page.evaluate(EXTRACT_SCRIPT);

        List<LinkInfo> links = new ArrayList<>();
        if (data.get("links") instanceof List<?> rawLinks) {
            for (Object item : rawLinks) {
                if (item instanceof Map<?, ?> m) {
                    String href = str(m.get("href"));
                    links.add(new LinkInfo(truncate(str(m.get("text"))), href, sameSite(href, siteHost)));
                }
            }
        }

        List<FormInfo> forms = new ArrayList<>();
        if (data.get("forms") instanceof List<?> rawForms) {
            for (Object item : rawForms) {
                if (item instanceof Map<?, ?> m) {
                    forms.add(new FormInfo(
                            truncate(str(m.get("action"))),
                            str(m.get("method")),
                            strings(m.get("fields")),
                            Boolean.TRUE.equals(m.get("hasPassword"))));
                }
            }
        }

        return new PageInfo(
                finalUrl,
                truncate(page.title()),
                response != null ? response.status() : null,
                fileName,
                truncate(str(data.get("metaDescription"))),
                truncate(str(data.get("language"))),
                strings(data.get("headings")),
                strings(data.get("navItems")),
                links,
                forms,
                strings(data.get("buttons")),
                intOf(data.get("imageCount")),
                intOf(data.get("imagesMissingAlt")),
                Boolean.TRUE.equals(data.get("hasSearchBox")),
                truncate(str(data.get("textSample"))));
    }
         // ---------------------------------------------------------------- agent session (Phase 5C)

    /**
     * Opens one isolated browser session and hands it to the task. The task only gets the small
     * AgentBrowser interface: it cannot click, type or run scripts of its own.
     */
    public <T> T runAgentSession(String startUrl, AgentTask<T> task) {
        if (!slots.tryAcquire()) {
            throw new BrowserUnavailableException("The server is busy. Please try again in a moment.");
        }
        List<String> blocked = Collections.synchronizedList(new ArrayList<>());
        List<String> consoleErrors = Collections.synchronizedList(new ArrayList<>());

        try (Playwright playwright = Playwright.create();
             Browser browser = openBrowser(playwright);
             BrowserContext context = browser.newContext(contextOptions())) {

            installSecurityGate(context, blocked);
            Page page = newConfiguredPage(context, consoleErrors);
            String siteHost = URI.create(startUrl).getHost();

            AgentBrowser agentBrowser = new AgentBrowser() {
                @Override
                public PageInfo open(String url) {
                    try {
                        PageInfo info = visit(page, url, siteHost);
                        if (info == null) {
                            leaveOffSitePage(page);
                            throw new BrowserActionException(
                                    "The link led to another website, so it was not inspected.");
                        }
                        return info;
                    } catch (PlaywrightException e) {
                        log.warn("Could not open a page: {}", e.getMessage());
                        throw new BrowserActionException("The page could not be opened.");
                    } catch (IOException e) {
                        throw new BrowserActionException("The screenshot could not be saved.");
                    }
                }

                @Override
                public PageInfo scroll(boolean down) {
                    try {
                        page.evaluate("d => window.scrollBy(0, d * window.innerHeight * 0.8)", down ? 1 : -1);
                        page.waitForTimeout(700);
                        PageInfo info = extractCurrent(page, null, siteHost);
                        if (info == null) {
                            leaveOffSitePage(page);
                            throw new BrowserActionException("The page moved to another website.");
                        }
                        return info;
                    } catch (PlaywrightException e) {
                        throw new BrowserActionException("Scrolling failed.");
                    } catch (IOException e) {
                        throw new BrowserActionException("The screenshot could not be saved.");
                    }
                }

                                @Override
                public PageInfo search(String term) {
                    try {
                        Locator box = page.locator(SEARCH_BOX_SELECTOR).first();
                        if (box.count() == 0) {
                            throw new BrowserActionException("No visible search box was found.");
                        }
                        if (!"ok".equals(box.evaluate(CHECK_SEARCH_BOX_SCRIPT))) {
                            throw new BrowserActionException(
                                    "The search box is not part of a simple, safe search form.");
                        }
                        box.fill(term);
                        box.press("Enter");
                        try {
                            page.waitForLoadState(LoadState.LOAD);
                        } catch (PlaywrightException ignored) {
                            // single-page apps may not reload; the pause below covers them
                        }
                        page.waitForTimeout(1200);
                        PageInfo info = extractCurrent(page, null, siteHost);
                        if (info == null) {
                            leaveOffSitePage(page);
                            throw new BrowserActionException("The search led to another website.");
                        }
                        return info;
                    } catch (PlaywrightException e) {
                        log.warn("Search failed: {}", e.getMessage());
                        throw new BrowserActionException("The search could not be completed.");
                    } catch (IOException e) {
                        throw new BrowserActionException("The screenshot could not be saved.");
                    }
                }
                
                @Override
                public PageInfo back() {
                    try {
                        Response response = page.goBack(new Page.GoBackOptions().setWaitUntil(WaitUntilState.LOAD));
                        if (response == null) {
                            throw new BrowserActionException("There is no previous page to go back to.");
                        }
                        PageInfo info = extractCurrent(page, response, siteHost);
                        if (info == null) {
                            throw new BrowserActionException("The previous page is on another website.");
                        }
                        return info;
                    } catch (PlaywrightException e) {
                        throw new BrowserActionException("Going back failed.");
                    } catch (IOException e) {
                        throw new BrowserActionException("The screenshot could not be saved.");
                    }
                }

                @Override
                public List<String> blockedRequests() {
                    return List.copyOf(blocked);
                }
            };

            return task.run(agentBrowser);

        } catch (PlaywrightException e) {
            log.warn("Browser failure during agent session: {}", e.getMessage());
            throw new BrowserUnavailableException("The browser could not open this website.");
        } finally {
            slots.release();
        }
    }

    private void leaveOffSitePage(Page page) {
        try {
            page.goBack();
        } catch (PlaywrightException ignored) {
            // nothing to recover
        }
    }
    // ---------------------------------------------------------------- shared helpers

    /** Security gate: EVERY request the page makes passes through our validator first. */
    private void installSecurityGate(BrowserContext context, List<String> blocked) {
        context.route("**/*", route -> {
            String requestUrl = route.request().url();
            if (isHarmlessInternalScheme(requestUrl) || urlValidator.validate(requestUrl).allowed()) {
                route.resume();
            } else {
                if (blocked.size() < MAX_LIST_SIZE) {
                    blocked.add(requestUrl);
                }
                route.abort();
            }
        });
    }

    private Page newConfiguredPage(BrowserContext context, List<String> consoleErrors) {
        Page page = context.newPage();
        page.setDefaultNavigationTimeout(20_000);
        page.setDefaultTimeout(10_000);
        // Console text comes from the website, so it is untrusted: truncate and store only.
        page.onConsoleMessage(message -> {
            if ("error".equals(message.type()) && consoleErrors.size() < MAX_LIST_SIZE) {
                consoleErrors.add(truncate(message.text()));
            }
        });
        return page;
    }

    private String saveScreenshot(Page page) throws IOException {
        String fileName = UUID.randomUUID() + ".png";
        Files.createDirectories(screenshotDir);
        byte[] png = page.screenshot(new Page.ScreenshotOptions().setFullPage(false));
        Files.write(screenshotDir.resolve(fileName), png);
        return fileName;
    }

    private Browser.NewContextOptions contextOptions() {
        Browser.NewContextOptions options = new Browser.NewContextOptions()
                .setAcceptDownloads(false)
                .setServiceWorkers(ServiceWorkerPolicy.BLOCK)
                .setViewportSize(1366, 768);
        if (proxyServer != null && !proxyServer.isBlank()) {
            options.setProxy(new Proxy(proxyServer));
        }
        return options;
    }

    private Browser openBrowser(Playwright playwright) {
        if (wsEndpoint != null && !wsEndpoint.isBlank()) {
            log.info("Using isolated browser worker");
            return playwright.chromium().connect(wsEndpoint);
        }
        log.warn("No browser worker configured: using a LOCAL browser (development only)");
        return playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));
    }

    private boolean isSafeToVisit(String href) {
        try {
            URI uri = URI.create(href);
            String scheme = uri.getScheme();
            if (scheme == null || !(scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))) {
                return false;
            }
            String pathAndQuery = (uri.getPath() == null ? "" : uri.getPath())
                    + (uri.getQuery() == null ? "" : "?" + uri.getQuery());
                       return !LinkSafety.isRisky(uri, "") && !LinkSafety.isFile(uri);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private boolean sameSite(String url, String siteHost) {
        try {
            String host = URI.create(url).getHost();
            return host != null && siteHost != null
                    && stripWww(host).equalsIgnoreCase(stripWww(siteHost));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private String stripWww(String host) {
        return host.toLowerCase().startsWith("www.") ? host.substring(4) : host;
    }

    /** Same page with or without #fragment or trailing slash counts as one page. */
    private String normalizeKey(String url) {
        try {
            URI u = URI.create(url);
            String path = (u.getRawPath() == null || u.getRawPath().isEmpty()) ? "/" : u.getRawPath();
            if (path.length() > 1 && path.endsWith("/")) {
                path = path.substring(0, path.length() - 1);
            }
            return u.getScheme() + "://" + stripWww(u.getHost()) + path
                    + (u.getRawQuery() != null ? "?" + u.getRawQuery() : "");
        } catch (RuntimeException e) {
            return url;
        }
    }

    private boolean isHarmlessInternalScheme(String url) {
        return url.startsWith("data:") || url.startsWith("blob:") || url.startsWith("about:");
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }

    private static int intOf(Object o) {
        return o instanceof Number n ? n.intValue() : 0;
    }

    private List<String> strings(Object o) {
        if (!(o instanceof List<?> list)) {
            return List.of();
        }
        return list.stream().map(item -> truncate(str(item))).limit(MAX_LIST_SIZE).toList();
    }

    private String truncate(String text) {
        if (text == null) {
            return "";
        }
        return text.length() <= MAX_TEXT_LENGTH ? text : text.substring(0, MAX_TEXT_LENGTH);
    }
}
package backend.browser;
import com.microsoft.playwright.options.Proxy;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Semaphore;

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
import com.microsoft.playwright.options.ServiceWorkerPolicy;
import com.microsoft.playwright.options.WaitUntilState;

import backend.urlvalidation.UrlValidator;

@Service
public class BrowserService {

    private static final Logger log = LoggerFactory.getLogger(BrowserService.class);

    private static final int MAX_LIST_SIZE = 50;
    private static final int MAX_TEXT_LENGTH = 200;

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

        // try-with-resources: the browser is ALWAYS closed, even if something fails.
                try (Playwright playwright = Playwright.create();
             Browser browser = openBrowser(playwright);
             BrowserContext context = browser.newContext(contextOptions())) {

            // Security gate: EVERY request the page makes (page, images, scripts,
            // redirects) passes through our validator before it leaves the browser.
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

            Page page = context.newPage();
            page.setDefaultNavigationTimeout(20_000);
            page.setDefaultTimeout(10_000);

            // Console text comes from the website, so it is untrusted: we only truncate and store it.
            page.onConsoleMessage(message -> {
                if ("error".equals(message.type()) && consoleErrors.size() < MAX_LIST_SIZE) {
                    consoleErrors.add(truncate(message.text()));
                }
            });

            Response response = page.navigate(safeUrl,
                    new Page.NavigateOptions().setWaitUntil(WaitUntilState.LOAD));

            String fileName = UUID.randomUUID() + ".png";
            Files.createDirectories(screenshotDir);
            byte[] png = page.screenshot(new Page.ScreenshotOptions().setFullPage(false));
            Files.write(screenshotDir.resolve(fileName), png);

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
    
    private boolean isHarmlessInternalScheme(String url) {
        return url.startsWith("data:") || url.startsWith("blob:") || url.startsWith("about:");
    }

    private String truncate(String text) {
        if (text == null) {
            return "";
        }
        return text.length() <= MAX_TEXT_LENGTH ? text : text.substring(0, MAX_TEXT_LENGTH);
    }
}
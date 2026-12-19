package backend.browser;

import java.util.List;

/** The only browser powers the AI agent has. Nothing else is exposed. */
public interface AgentBrowser {

    /** Opens a page by URL. Throws BrowserActionException if it fails or leaves the site. */
    PageInfo open(String url);

    PageInfo scroll(boolean down);

    /** Types a validated phrase into the page's search box and submits it. */
    PageInfo search(String term);

    PageInfo back();

    List<String> blockedRequests();
}
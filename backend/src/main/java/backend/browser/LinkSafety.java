package backend.browser;

import java.net.URI;
import java.util.regex.Pattern;

/** Shared rules for links that must not be opened automatically. */
public final class LinkSafety {

    private static final Pattern RISKY_URL = Pattern.compile(
            "(?i)(logout|log-out|signout|sign-out|delete|remove|unsubscribe|checkout|payment|order|download)");
    private static final Pattern RISKY_TEXT = Pattern.compile(
            "(?i)\\b(buy now|purchase|pay|payment|checkout|place order|delete|remove|log ?out|sign ?out"
                    + "|unsubscribe|donate|cancel)\\b");
    private static final Pattern FILE_PATH = Pattern.compile(
            "(?i)\\.(pdf|zip|rar|7z|gz|tar|exe|msi|dmg|apk|iso|mp3|mp4|avi|mov|docx?|xlsx?|pptx?)$");

    private LinkSafety() {
    }

    public static boolean isFile(URI uri) {
        return FILE_PATH.matcher(uri.getPath() == null ? "" : uri.getPath()).find();
    }

    /** True if the address or the visible link text suggests a side effect. Errs on the side of caution. */
    public static boolean isRisky(URI uri, String linkText) {
        String pathAndQuery = (uri.getPath() == null ? "" : uri.getPath())
                + (uri.getQuery() == null ? "" : "?" + uri.getQuery());
        return RISKY_URL.matcher(pathAndQuery).find()
                || RISKY_TEXT.matcher(linkText == null ? "" : linkText).find();
    }
}
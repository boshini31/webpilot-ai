package backend.browser;

import java.util.List;

public record PageInfo(
        String url,
        String title,
        Integer statusCode,
        String screenshotFile,
        String metaDescription,
        String language,
        List<String> headings,
        List<String> navItems,
        List<LinkInfo> links,
        List<FormInfo> forms,
        List<String> buttons,
        int imageCount,
        int imagesMissingAlt,
        boolean hasSearchBox,
        String textSample) {
}
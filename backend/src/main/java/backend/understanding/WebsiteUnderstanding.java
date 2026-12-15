package backend.understanding;

import java.util.List;

public record WebsiteUnderstanding(
        String startUrl,
        int pagesInspected,
        String siteTitle,
        String siteDescription,            // observed: the site's own words
        SiteCategory category,             // inferred
        Confidence confidence,
        List<String> categorySignals,      // the evidence behind the category
        List<String> alternativeCategories,
        String targetAudienceHypothesis,   // inferred, not observed
        List<String> primaryActions,       // observed link and button texts
        StructureNode structure,
        List<Persona> personas,
        List<String> limitations) {
}
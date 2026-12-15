package backend.understanding;

import java.util.List;

/** One node of the website map. Built only from what the browser observed. */
public record StructureNode(
        String label,
        String type,        // PAGE, SECTION, FILE, GROUP, HEADING, FEATURE, EXTERNAL
        String url,
        boolean inspected,  // true only if the agent actually read this page or section
        List<StructureNode> children) {
}
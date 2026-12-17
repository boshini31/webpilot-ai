package backend.ai;

/** Cleans untrusted website text before it is placed in a prompt. */
public final class PromptSanitizer {

    private PromptSanitizer() {
    }

    public static String clean(String text, int maxLength) {
        if (text == null) {
            return "";
        }
        String cleaned = text
                .replaceAll("\\p{Cntrl}", " ")   // control characters and line breaks
                .replace("<", " ")               // so the site cannot fake our <website_data> tags
                .replace(">", " ")
                .replaceAll("\\s+", " ")
                .trim();
        return cleaned.length() <= maxLength ? cleaned : cleaned.substring(0, maxLength);
    }
}
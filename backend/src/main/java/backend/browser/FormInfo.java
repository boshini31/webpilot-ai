package backend.browser;

import java.util.List;

public record FormInfo(String action, String method, List<String> fields, boolean hasPasswordField) {
}
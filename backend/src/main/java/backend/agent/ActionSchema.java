package backend.agent;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

public final class ActionSchema {

    private ActionSchema() {
    }

    public static final Map<String, Object> SCHEMA = Map.of(
            "type", "object",
            "additionalProperties", false,
            "required", List.of("action", "targetId", "argument", "reason"),
            "properties", Map.of(
                    "action", Map.of("type", "string",
                            "enum", Arrays.stream(ActionType.values()).map(Enum::name).toList()),
                    "targetId", Map.of("type", List.of("string", "null"),
                            "description", "Menu ID such as L3, for OPEN_LINK only"),
                    "argument", Map.of("type", List.of("string", "null"),
                            "description", "UP or DOWN for SCROLL; a short search phrase for SEARCH; otherwise null"),
                    "reason", Map.of("type", "string",
                            "description", "One short sentence on why this helps the user journey")));
}
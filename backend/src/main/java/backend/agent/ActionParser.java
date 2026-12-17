package backend.agent;

import java.util.Locale;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import backend.ai.PromptSanitizer;
import tools.jackson.databind.json.JsonMapper;

/** Turns the AI's JSON into an AgentAction, rejecting anything outside the allowed shape. */
@Component
public class ActionParser {

    public record ParseResult(boolean ok, AgentAction action, String error) {
        static ParseResult success(AgentAction action) {
            return new ParseResult(true, action, null);
        }

        static ParseResult failure(String error) {
            return new ParseResult(false, null, error);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Raw(String action, String targetId, String argument, String reason) {
    }

    private static final Pattern TARGET_ID = Pattern.compile("^L\\d{1,3}$");

    private final JsonMapper mapper = JsonMapper.builder().build();

    public ParseResult parse(String json) {
        Raw raw;
        try {
            raw = mapper.readValue(json, Raw.class);
        } catch (RuntimeException e) {
            return ParseResult.failure("The proposed action was not valid JSON.");
        }
        if (raw == null || raw.action() == null) {
            return ParseResult.failure("The proposed action had no action type.");
        }

        ActionType type;
        try {
            type = ActionType.valueOf(raw.action().trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return ParseResult.failure("That action type is not allowed.");
        }

        String target = raw.targetId() == null || raw.targetId().isBlank() ? null : raw.targetId().trim();
        if (target != null && !TARGET_ID.matcher(target).matches()) {
            return ParseResult.failure("The target ID has an invalid format.");
        }

        String argument = PromptSanitizer.clean(raw.argument(), 20);
        return ParseResult.success(new AgentAction(
                type,
                target,
                argument.isEmpty() ? null : argument,
                PromptSanitizer.clean(raw.reason(), 200)));
    }
}
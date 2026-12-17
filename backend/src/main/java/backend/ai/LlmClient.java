package backend.ai;

import java.util.Map;

public interface LlmClient {

    boolean isConfigured();

    /** Sends one request and returns the model's JSON answer as text. Throws LlmException on failure. */
    String completeJson(String systemPrompt, String userContent, String schemaName, Map<String, Object> schema);
}
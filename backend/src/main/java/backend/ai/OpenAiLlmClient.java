package backend.ai;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import tools.jackson.databind.json.JsonMapper;

/** Client for any provider that offers an OpenAI-compatible /chat/completions API. */
@Component
public class OpenAiLlmClient implements LlmClient {

    private static final Logger log = LoggerFactory.getLogger(OpenAiLlmClient.class);
    
    private static final int MAX_ATTEMPTS = 3;
    private static final Set<Integer> RETRYABLE = Set.of(429, 500, 502, 503, 504);
    
    @JsonIgnoreProperties(ignoreUnknown = true)
    record ChatResponse(List<Choice> choices) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Choice(Message message) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Message(String content) {
    }

    private final JsonMapper mapper = JsonMapper.builder().build();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    private final String apiKey;
    private final String model;
    private final String baseUrl;
    private final String jsonMode;
    private final int maxTokens;

    public OpenAiLlmClient(@Value("${webpilot.ai.api-key:}") String apiKey,
                           @Value("${webpilot.ai.model}") String model,
                           @Value("${webpilot.ai.base-url}") String baseUrl,
                           @Value("${webpilot.ai.json-mode:schema}") String jsonMode,
                           @Value("${webpilot.ai.max-tokens:4000}") int maxTokens) {
        this.apiKey = apiKey;
        this.model = model;
        this.baseUrl = baseUrl;
        this.jsonMode = jsonMode;
        this.maxTokens = maxTokens;
    }

    @Override
    public boolean isConfigured() {
        return apiKey != null && !apiKey.isBlank() && !apiKey.contains("your_key_here")
                && !apiKey.contains("your_real_key");
    }

    @Override
    public String completeJson(String systemPrompt, String userContent, String schemaName,
                               Map<String, Object> schema) {
        try {
            String system = systemPrompt;
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("model", model);

            if ("object".equalsIgnoreCase(jsonMode)) {
                // Plain JSON mode: describe the shape in the prompt. Our code validates the answer afterwards.
                body.put("response_format", Map.of("type", "json_object"));
                system = systemPrompt + "\n\nReturn a single JSON object that follows this JSON schema exactly:\n"
                        + mapper.writeValueAsString(schema);
            } else {
                body.put("response_format", Map.of(
                        "type", "json_schema",
                        "json_schema", Map.of("name", schemaName, "strict", true, "schema", schema)));
            }

            body.put("messages", List.of(
                    Map.of("role", "system", "content", system),
                    Map.of("role", "user", "content", userContent)));
            body.put("max_tokens", maxTokens);

            HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/chat/completions"))
                    .timeout(Duration.ofSeconds(60))
                    .header("Authorization", "Bearer " + apiKey)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body)))
                    .build();

                        HttpResponse<String> response = sendWithRetry(request);

            if (response.statusCode() != 200) {
                // Log the status and the provider's short error message. Never the key or our prompt.
                String detail = response.body() == null ? "" : response.body();
                if (detail.length() > 300) {
                    detail = detail.substring(0, 300);
                }
                log.warn("AI request failed with HTTP status {}: {}", response.statusCode(), detail);
                throw new LlmException("The AI service returned an error (HTTP " + response.statusCode() + ").");
            }

            ChatResponse parsed = mapper.readValue(response.body(), ChatResponse.class);
            if (parsed.choices() == null || parsed.choices().isEmpty()
                    || parsed.choices().get(0).message() == null
                    || parsed.choices().get(0).message().content() == null) {
                throw new LlmException("The AI service returned an empty answer.");
            }
            return parsed.choices().get(0).message().content();

        } catch (IOException e) {
            log.warn("AI request could not be sent: {}", e.getClass().getSimpleName());
            throw new LlmException("The AI service could not be reached.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new LlmException("The AI request was interrupted.");
        } catch (LlmException e) {
            throw e;
        } catch (RuntimeException e) {
            log.warn("AI response could not be read: {}", e.getClass().getSimpleName());
            throw new LlmException("The AI response could not be read.");
        }
    }
        /** Retries only when the AI service says it is busy or temporarily broken. */
    private HttpResponse<String> sendWithRetry(HttpRequest request) throws IOException, InterruptedException {
        HttpResponse<String> response = null;
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (!RETRYABLE.contains(response.statusCode()) || attempt == MAX_ATTEMPTS) {
                return response;
            }
            log.warn("AI service busy (HTTP {}), retrying (attempt {} of {})",
                    response.statusCode(), attempt + 1, MAX_ATTEMPTS);
            Thread.sleep(2000L * attempt);   // waits 2 seconds, then 4 seconds
        }
        return response;
    }
}
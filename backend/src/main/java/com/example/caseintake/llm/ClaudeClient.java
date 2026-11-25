package com.example.caseintake.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpRequest;
import java.time.Duration;
import java.util.Base64;

/**
 * Anthropic Claude over the Messages API. The key is sent in a header and never stored anywhere. A PDF attachment is sent
 * as a document block, which Claude reads as pages with their text and images, so an image-only PDF can be transcribed.
 * Rate limits (429) and overload (529) are retried with backoff, honouring Retry-After; see {@link HttpLlmClient}.
 *
 * <p>No sampling settings are sent: some current Claude models refuse them, and reproducibility here comes from
 * recording every exchange and replaying it, not from the model being deterministic.
 */
public class ClaudeClient extends HttpLlmClient {

    /** Settings for one Claude client. maxTokens is the most the model may write in one answer. */
    public record Settings(String baseUrl, String modelName, String apiKey, int maxAttempts, Duration baseDelay,
                           int maxTokens) {
        public static final String DEFAULT_BASE_URL = "https://api.anthropic.com";
        public static final int DEFAULT_MAX_TOKENS = 16_000;
    }

    private static final String API_VERSION = "2023-06-01";
    private static final String TRUNCATED = "max_tokens";

    private final Settings settings;

    public ClaudeClient(Settings settings) {
        super("Claude", settings.maxAttempts(), settings.baseDelay());
        if (settings.apiKey() == null || settings.apiKey().isBlank()) {
            throw new IllegalStateException("No Anthropic API key. Set the ANTHROPIC_API_KEY environment variable.");
        }
        this.settings = settings;
    }

    @Override
    protected String modelLabel() {
        return "claude/" + settings.modelName();
    }

    @Override
    protected HttpRequest buildRequest(LlmRequest request) {
        ObjectNode body = MAPPER.createObjectNode();
        body.put("model", settings.modelName());
        body.put("max_tokens", settings.maxTokens());
        body.put("system", request.system());
        ArrayNode content = body.putArray("messages").addObject().put("role", "user").putArray("content");
        // Files first, then the instruction that refers to them.
        for (LlmRequest.Attachment attachment : request.attachments()) {
            ObjectNode block = content.addObject();
            block.put("type", "document");
            ObjectNode source = block.putObject("source");
            source.put("type", "base64");
            source.put("media_type", attachment.mimeType());
            source.put("data", Base64.getEncoder().encodeToString(attachment.data()));
        }
        content.addObject().put("type", "text").put("text", request.user());
        return HttpRequest.newBuilder(URI.create(settings.baseUrl() + "/v1/messages"))
                .timeout(REQUEST_TIMEOUT)
                .header("Content-Type", "application/json")
                .header("x-api-key", settings.apiKey())
                .header("anthropic-version", API_VERSION)
                .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
                .build();
    }

    @Override
    protected String extractText(String responseBody) {
        try {
            JsonNode root = MAPPER.readTree(responseBody);
            if (TRUNCATED.equals(root.path("stop_reason").asText())) {
                // A JSON answer cut off half way is worse than no answer: say so instead of passing it on.
                throw new LlmException("Claude stopped at the token limit (" + settings.maxTokens()
                        + "); the answer is incomplete");
            }
            StringBuilder text = new StringBuilder();
            for (JsonNode block : root.path("content")) {
                if ("text".equals(block.path("type").asText())) {
                    text.append(block.path("text").asText());
                }
            }
            if (text.isEmpty()) {
                throw new LlmException("Claude response had no text");
            }
            return text.toString();
        } catch (IOException e) {
            throw new LlmException("Claude response was not valid JSON", e);
        }
    }
}

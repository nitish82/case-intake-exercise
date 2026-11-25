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
 * Google Gemini over its REST API. The key is sent in a header and never stored anywhere. Retrying is shared with the
 * other providers (see {@link HttpLlmClient}); Gemini's per-day free-tier limit is recognised and not retried.
 */
public class GeminiClient extends HttpLlmClient {

    /** Settings for one Gemini client. */
    public record Settings(String baseUrl, String modelName, String apiKey, int maxAttempts, Duration baseDelay) {
        public static final String DEFAULT_BASE_URL = "https://generativelanguage.googleapis.com";
    }

    /** Gemini names the quota that was hit; this one is the daily limit of the free tier. */
    private static final String DAILY_LIMIT_MARKER = "PerDay";

    private final Settings settings;

    public GeminiClient(Settings settings) {
        super("Gemini", settings.maxAttempts(), settings.baseDelay());
        if (settings.apiKey() == null || settings.apiKey().isBlank()) {
            throw new IllegalStateException("No Gemini API key. Set the GEMINI_API_KEY environment variable.");
        }
        this.settings = settings;
    }

    @Override
    protected String modelLabel() {
        return "gemini/" + settings.modelName();
    }

    @Override
    protected boolean isDailyLimit(int status, String responseBody) {
        return responseBody.contains(DAILY_LIMIT_MARKER);
    }

    @Override
    protected HttpRequest buildRequest(LlmRequest request) {
        ObjectNode body = MAPPER.createObjectNode();
        body.putObject("systemInstruction").putArray("parts").addObject().put("text", request.system());
        ObjectNode content = body.putArray("contents").addObject();
        content.put("role", "user");
        ArrayNode parts = content.putArray("parts");
        parts.addObject().put("text", request.user());
        for (LlmRequest.Attachment attachment : request.attachments()) {
            ObjectNode inline = parts.addObject().putObject("inlineData");
            inline.put("mimeType", attachment.mimeType());
            inline.put("data", Base64.getEncoder().encodeToString(attachment.data()));
        }
        ObjectNode config = body.putObject("generationConfig");
        if (request.json()) {
            config.put("responseMimeType", "application/json");
        }
        config.put("temperature", 0);
        URI uri = URI.create(settings.baseUrl() + "/v1beta/models/" + settings.modelName() + ":generateContent");
        return HttpRequest.newBuilder(uri)
                .timeout(REQUEST_TIMEOUT)
                .header("Content-Type", "application/json")
                .header("x-goog-api-key", settings.apiKey())
                .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
                .build();
    }

    @Override
    protected String extractText(String responseBody) {
        try {
            JsonNode text = MAPPER.readTree(responseBody).path("candidates").path(0).path("content").path("parts").path(0).path("text");
            if (!text.isTextual()) {
                throw new LlmException("Gemini response had no text part");
            }
            return text.asText();
        } catch (IOException e) {
            throw new LlmException("Gemini response was not valid JSON", e);
        }
    }
}

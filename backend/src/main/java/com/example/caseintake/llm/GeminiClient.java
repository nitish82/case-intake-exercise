package com.example.caseintake.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Base64;
import java.util.Optional;

/**
 * Google Gemini over its REST API. The key is sent in a header and never stored anywhere. Rate limits (429)
 * and transient server errors (5xx) are retried with exponential backoff, honouring Retry-After.
 */
public class GeminiClient implements LlmClient {

    /** Settings for one Gemini client. */
    public record Settings(String baseUrl, String modelName, String apiKey, int maxAttempts, Duration baseDelay) {
        public static final String DEFAULT_BASE_URL = "https://generativelanguage.googleapis.com";
    }

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final int HTTP_TOO_MANY_REQUESTS = 429;
    /** Gemini names the quota that was hit; this one is the daily limit of the free tier. */
    private static final String DAILY_LIMIT_MARKER = "PerDay";
    private static final int MAX_DETAIL_LENGTH = 300;

    private final Settings settings;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(20)).build();

    public GeminiClient(Settings settings) {
        if (settings.apiKey() == null || settings.apiKey().isBlank()) {
            throw new IllegalStateException("No Gemini API key. Set the GEMINI_API_KEY environment variable.");
        }
        this.settings = settings;
    }

    @Override
    public LlmResponse complete(LlmRequest request) {
        HttpRequest http = buildRequest(request);
        for (int attempt = 1; ; attempt++) {
            HttpResponse<String> response = send(http);
            int status = response.statusCode();
            if (status == 200) {
                return new LlmResponse(extractText(response.body()), "gemini/" + settings.modelName());
            }
            // A per-minute limit passes if we wait; a per-day limit will not pass for hours, so waiting only wastes time.
            boolean dailyLimit = status == HTTP_TOO_MANY_REQUESTS && response.body().contains(DAILY_LIMIT_MARKER);
            boolean retryable = (status == HTTP_TOO_MANY_REQUESTS && !dailyLimit) || status >= 500;
            if (!retryable || attempt >= settings.maxAttempts()) {
                String detail = providerMessage(response.body());
                throw new LlmException("Gemini returned HTTP " + status + " after " + attempt + " attempt(s)"
                        + (detail.isEmpty() ? "" : ": " + detail));
            }
            pause(delayFor(attempt, response));
        }
    }

    private HttpRequest buildRequest(LlmRequest request) {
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
                .timeout(Duration.ofSeconds(180))
                .header("Content-Type", "application/json")
                .header("x-goog-api-key", settings.apiKey())
                .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
                .build();
    }

    private HttpResponse<String> send(HttpRequest request) {
        try {
            return http.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new LlmException("Gemini request failed", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new LlmException("Interrupted while calling Gemini", e);
        }
    }

    /** The provider's own explanation, shortened, so a failure says why (for example which quota was used up). */
    private static String providerMessage(String responseBody) {
        try {
            String message = MAPPER.readTree(responseBody).path("error").path("message").asText("");
            String firstLine = message.lines().findFirst().orElse("").strip();
            return firstLine.length() > MAX_DETAIL_LENGTH ? firstLine.substring(0, MAX_DETAIL_LENGTH) + "..." : firstLine;
        } catch (IOException e) {
            return "";
        }
    }

    private static String extractText(String responseBody) {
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

    private Duration delayFor(int attempt, HttpResponse<String> response) {
        Optional<Duration> retryAfter = response.headers().firstValue("Retry-After").flatMap(GeminiClient::seconds);
        return retryAfter.orElse(settings.baseDelay().multipliedBy(1L << (attempt - 1)));
    }

    private static Optional<Duration> seconds(String header) {
        try {
            return Optional.of(Duration.ofSeconds(Long.parseLong(header.trim())));
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    private static void pause(Duration delay) {
        try {
            Thread.sleep(delay.toMillis());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new LlmException("Interrupted while waiting to retry", e);
        }
    }
}

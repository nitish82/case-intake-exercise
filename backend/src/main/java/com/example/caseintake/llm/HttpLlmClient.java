package com.example.caseintake.llm;

import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Optional;

/**
 * What every provider reached over HTTP shares: sending the request, retrying rate limits and overload with exponential
 * backoff (honouring Retry-After), giving up at once on limits that waiting will not clear, and reporting the provider's
 * own explanation when it fails. A provider only says how to build its request, read its answer and recognise a daily limit.
 */
abstract class HttpLlmClient implements LlmClient {

    protected static final ObjectMapper MAPPER = new ObjectMapper();
    protected static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(180);

    private static final int HTTP_OK = 200;
    private static final int HTTP_TOO_MANY_REQUESTS = 429;
    private static final int MAX_DETAIL_LENGTH = 300;

    private final String providerName;
    private final int maxAttempts;
    private final Duration baseDelay;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(20)).build();

    protected HttpLlmClient(String providerName, int maxAttempts, Duration baseDelay) {
        this.providerName = providerName;
        this.maxAttempts = maxAttempts;
        this.baseDelay = baseDelay;
    }

    /** The HTTP request for one call, with the key in a header. */
    protected abstract HttpRequest buildRequest(LlmRequest request);

    /** The model's text from a successful response body. */
    protected abstract String extractText(String responseBody);

    /** Provider and model written as provider/model. */
    protected abstract String modelLabel();

    /** A limit that will not pass for hours (for example a per-day quota), so retrying only wastes time. */
    protected boolean isDailyLimit(int status, String responseBody) {
        return false;
    }

    @Override
    public final LlmResponse complete(LlmRequest request) {
        HttpRequest httpRequest = buildRequest(request);
        for (int attempt = 1; ; attempt++) {
            HttpResponse<String> response = send(httpRequest);
            int status = response.statusCode();
            if (status == HTTP_OK) {
                return new LlmResponse(extractText(response.body()), modelLabel());
            }
            boolean retryable = (status == HTTP_TOO_MANY_REQUESTS && !isDailyLimit(status, response.body())) || status >= 500;
            if (!retryable || attempt >= maxAttempts) {
                String detail = providerMessage(response.body());
                throw new LlmException(providerName + " returned HTTP " + status + " after " + attempt + " attempt(s)"
                        + (detail.isEmpty() ? "" : ": " + detail));
            }
            pause(delayFor(attempt, response));
        }
    }

    private HttpResponse<String> send(HttpRequest request) {
        try {
            return http.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new LlmException(providerName + " request failed", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new LlmException("Interrupted while calling " + providerName, e);
        }
    }

    /** The provider's own explanation (error.message), shortened, so a failure says why. Both providers use this shape. */
    private static String providerMessage(String responseBody) {
        try {
            String message = MAPPER.readTree(responseBody).path("error").path("message").asText("");
            String firstLine = message.lines().findFirst().orElse("").strip();
            return firstLine.length() > MAX_DETAIL_LENGTH ? firstLine.substring(0, MAX_DETAIL_LENGTH) + "..." : firstLine;
        } catch (IOException e) {
            return "";
        }
    }

    private Duration delayFor(int attempt, HttpResponse<String> response) {
        Optional<Duration> retryAfter = response.headers().firstValue("Retry-After").flatMap(HttpLlmClient::seconds);
        return retryAfter.orElse(baseDelay.multipliedBy(1L << (attempt - 1)));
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

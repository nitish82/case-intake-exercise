package com.example.caseintake.llm;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Runs the real client against a local fake server, so no network or key is needed. */
class GeminiClientTest {

    private static final String OK_BODY = "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"{\\\"cases\\\":[]}\"}]}}]}";

    private HttpServer server;
    private final AtomicInteger calls = new AtomicInteger();
    private final AtomicReference<String> keyHeader = new AtomicReference<>();
    private final AtomicReference<String> lastBody = new AtomicReference<>();
    private final AtomicInteger failuresBeforeSuccess = new AtomicInteger();
    private volatile int failureStatus = 429;
    private volatile String failureBody = "{}";

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            calls.incrementAndGet();
            keyHeader.set(exchange.getRequestHeaders().getFirst("x-goog-api-key"));
            lastBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            boolean fail = failuresBeforeSuccess.getAndDecrement() > 0;
            byte[] body = (fail ? failureBody : OK_BODY).getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(fail ? failureStatus : 200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private GeminiClient client(int maxAttempts) {
        String base = "http://127.0.0.1:" + server.getAddress().getPort();
        return new GeminiClient(new GeminiClient.Settings(base, "test-model", "secret-test-key", maxAttempts, Duration.ofMillis(5)));
    }

    @Test
    void returnsTheModelTextAndSendsKeyInHeaderOnly() {
        LlmResponse response = client(3).complete(new LlmRequest("D01", "sys", "usr"));
        assertThat(response.text()).isEqualTo("{\"cases\":[]}");
        assertThat(response.model()).isEqualTo("gemini/test-model");
        assertThat(keyHeader.get()).isEqualTo("secret-test-key");
    }

    @Test
    void retriesRateLimitsThenSucceeds() {
        failuresBeforeSuccess.set(2);
        LlmResponse response = client(5).complete(new LlmRequest("D01", "sys", "usr"));
        assertThat(response.text()).isEqualTo("{\"cases\":[]}");
        assertThat(calls.get()).isEqualTo(3);
    }

    @Test
    void givesUpAfterMaxAttempts() {
        failuresBeforeSuccess.set(10);
        assertThatThrownBy(() -> client(3).complete(new LlmRequest("D01", "sys", "usr")))
                .isInstanceOf(LlmException.class)
                .hasMessageContaining("429");
        assertThat(calls.get()).isEqualTo(3);
    }

    @Test
    void aDailyQuotaIsNotRetriedAndTheProviderExplanationIsKept() {
        failuresBeforeSuccess.set(10);
        failureBody = "{\"error\":{\"message\":\"You exceeded your current quota. Quota exceeded for metric: requests, "
                + "limit: 20\\nPlease retry in 18h59m.\",\"details\":[{\"quotaId\":\"GenerateRequestsPerDayPerProjectPerModel-FreeTier\"}]}}";
        assertThatThrownBy(() -> client(6).complete(new LlmRequest("D01", "sys", "usr")))
                .isInstanceOf(LlmException.class)
                .hasMessageContaining("429")
                .hasMessageContaining("exceeded your current quota");
        assertThat(calls.get()).as("waiting would not help, so it fails at once").isEqualTo(1);
    }

    @Test
    void sendsAnAttachmentInlineAndAsksForPlainTextWhenNotJson() {
        LlmRequest.Attachment pdf = new LlmRequest.Attachment("s.pdf", "application/pdf", new byte[] {1, 2, 3});
        client(1).complete(new LlmRequest("S03-transcription", "sys", "read it", java.util.List.of(pdf), false));

        assertThat(lastBody.get()).contains("\"inlineData\"").contains("application/pdf")
                .contains(java.util.Base64.getEncoder().encodeToString(new byte[] {1, 2, 3}));
        assertThat(lastBody.get()).as("plain text answer, so no JSON response type").doesNotContain("responseMimeType");
    }

    @Test
    void aJsonRequestAsksForAJsonAnswer() {
        client(1).complete(new LlmRequest("D01", "sys", "usr"));
        assertThat(lastBody.get()).contains("responseMimeType");
    }

    @Test
    void doesNotRetryClientErrors() {
        failuresBeforeSuccess.set(10);
        failureStatus = 400;
        assertThatThrownBy(() -> client(5).complete(new LlmRequest("D01", "sys", "usr")))
                .isInstanceOf(LlmException.class);
        assertThat(calls.get()).isEqualTo(1);
    }

    @Test
    void refusesToStartWithoutAKey() {
        assertThatThrownBy(() -> new GeminiClient(new GeminiClient.Settings("http://x", "m", " ", 1, Duration.ZERO)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("GEMINI_API_KEY");
    }
}

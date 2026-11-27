package com.example.caseintake.llm;

import com.example.caseintake.pipeline.PipelineCli;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Runs the real Claude client against a local fake of the Anthropic API, so no network or key is needed. */
class ClaudeClientTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String OK_BODY =
            "{\"type\":\"message\",\"stop_reason\":\"end_turn\",\"content\":[{\"type\":\"text\",\"text\":\"{\\\"cases\\\":[]}\"}]}";

    private HttpServer server;
    private final AtomicInteger calls = new AtomicInteger();
    private final AtomicReference<String> body = new AtomicReference<>();
    private final AtomicReference<String> keyHeader = new AtomicReference<>();
    private final AtomicReference<String> versionHeader = new AtomicReference<>();
    private final AtomicReference<String> path = new AtomicReference<>();
    private final AtomicInteger failuresBeforeSuccess = new AtomicInteger();
    private volatile int failureStatus = 529;
    private volatile String failureBody = "{}";
    private volatile String successBody = OK_BODY;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            calls.incrementAndGet();
            path.set(exchange.getRequestURI().getPath());
            keyHeader.set(exchange.getRequestHeaders().getFirst("x-api-key"));
            versionHeader.set(exchange.getRequestHeaders().getFirst("anthropic-version"));
            body.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            boolean fail = failuresBeforeSuccess.getAndDecrement() > 0;
            byte[] answer = (fail ? failureBody : successBody).getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(fail ? failureStatus : 200, answer.length);
            exchange.getResponseBody().write(answer);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private ClaudeClient client(int maxAttempts) {
        String base = "http://127.0.0.1:" + server.getAddress().getPort();
        return new ClaudeClient(new ClaudeClient.Settings(base, "test-model", "secret-test-key", maxAttempts,
                Duration.ofMillis(5), 1234));
    }

    @Test
    void sendsTheMessagesRequestWithTheKeyInAHeaderOnly() throws Exception {
        LlmResponse response = client(1).complete(new LlmRequest("D01", "be careful", "the document"));

        assertThat(path.get()).isEqualTo("/v1/messages");
        assertThat(keyHeader.get()).isEqualTo("secret-test-key");
        assertThat(versionHeader.get()).isEqualTo("2023-06-01");
        JsonNode sent = JSON.readTree(body.get());
        assertThat(sent.path("model").asText()).isEqualTo("test-model");
        assertThat(sent.path("max_tokens").asInt()).isEqualTo(1234);
        assertThat(sent.path("system").asText()).isEqualTo("be careful");
        assertThat(sent.path("messages").get(0).path("role").asText()).isEqualTo("user");
        assertThat(sent.path("messages").get(0).path("content").get(0).path("text").asText()).isEqualTo("the document");
        assertThat(body.get()).as("the key is never part of the body").doesNotContain("secret-test-key");
        assertThat(sent.has("temperature")).as("no sampling settings: some Claude models refuse them").isFalse();
        assertThat(response.text()).isEqualTo("{\"cases\":[]}");
        assertThat(response.model()).isEqualTo("claude/test-model");
    }

    @Test
    void sendsAPdfAsADocumentBlockBeforeTheInstruction() throws Exception {
        byte[] bytes = {1, 2, 3, 4};
        LlmRequest.Attachment pdf = new LlmRequest.Attachment("s.pdf", "application/pdf", bytes);

        client(1).complete(new LlmRequest("S03-transcription", "sys", "read it", List.of(pdf), false));

        JsonNode content = JSON.readTree(body.get()).path("messages").get(0).path("content");
        assertThat(content.get(0).path("type").asText()).isEqualTo("document");
        assertThat(content.get(0).path("source").path("type").asText()).isEqualTo("base64");
        assertThat(content.get(0).path("source").path("media_type").asText()).isEqualTo("application/pdf");
        assertThat(content.get(0).path("source").path("data").asText()).isEqualTo(Base64.getEncoder().encodeToString(bytes));
        assertThat(content.get(1).path("type").asText()).isEqualTo("text");
        assertThat(content.get(1).path("text").asText()).isEqualTo("read it");
    }

    @Test
    void joinsTheTextBlocksAndIgnoresOtherBlocks() {
        successBody = "{\"stop_reason\":\"end_turn\",\"content\":[{\"type\":\"thinking\",\"thinking\":\"hmm\"},"
                + "{\"type\":\"text\",\"text\":\"one \"},{\"type\":\"text\",\"text\":\"two\"}]}";
        assertThat(client(1).complete(new LlmRequest("D01", "s", "u")).text()).isEqualTo("one two");
    }

    @Test
    void refusesAnAnswerThatWasCutOffAtTheTokenLimit() {
        successBody = "{\"stop_reason\":\"max_tokens\",\"content\":[{\"type\":\"text\",\"text\":\"{\\\"cases\\\":[{\\\"label\"}]}";
        assertThatThrownBy(() -> client(1).complete(new LlmRequest("D08", "s", "u")))
                .isInstanceOf(LlmException.class)
                .hasMessageContaining("token limit")
                .hasMessageContaining("1234");
    }

    @Test
    void anAnswerWithNoTextFailsLoudly() {
        successBody = "{\"stop_reason\":\"end_turn\",\"content\":[]}";
        assertThatThrownBy(() -> client(1).complete(new LlmRequest("D01", "s", "u")))
                .isInstanceOf(LlmException.class)
                .hasMessageContaining("no text");
    }

    @Test
    void retriesOverloadAndRateLimitsThenSucceeds() {
        failuresBeforeSuccess.set(2);
        assertThat(client(5).complete(new LlmRequest("D01", "s", "u")).text()).isEqualTo("{\"cases\":[]}");
        assertThat(calls.get()).isEqualTo(3);

        calls.set(0);
        failuresBeforeSuccess.set(1);
        failureStatus = 429;
        client(5).complete(new LlmRequest("D01", "s", "u"));
        assertThat(calls.get()).isEqualTo(2);
    }

    @Test
    void givesUpAfterTheMaximumAttemptsAndSaysWhy() {
        failuresBeforeSuccess.set(10);
        failureBody = "{\"type\":\"error\",\"error\":{\"type\":\"overloaded_error\",\"message\":\"Overloaded\"}}";
        assertThatThrownBy(() -> client(3).complete(new LlmRequest("D01", "s", "u")))
                .isInstanceOf(LlmException.class)
                .hasMessageContaining("Claude returned HTTP 529")
                .hasMessageContaining("Overloaded");
        assertThat(calls.get()).isEqualTo(3);
    }

    @Test
    void doesNotRetryAWrongKeyOrABadRequest() {
        failuresBeforeSuccess.set(10);
        failureStatus = 401;
        failureBody = "{\"type\":\"error\",\"error\":{\"type\":\"authentication_error\",\"message\":\"invalid x-api-key\"}}";
        assertThatThrownBy(() -> client(5).complete(new LlmRequest("D01", "s", "u")))
                .isInstanceOf(LlmException.class)
                .hasMessageContaining("401")
                .hasMessageContaining("invalid x-api-key");
        assertThat(calls.get()).isEqualTo(1);
    }

    @Test
    void refusesToStartWithoutAKeyAndSaysWhichVariableToSet() {
        assertThatThrownBy(() -> new ClaudeClient(new ClaudeClient.Settings("http://x", "m", " ", 1, Duration.ZERO, 10)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("ANTHROPIC_API_KEY");
    }

    @Test
    void theCommandLineRefusesAnUnknownProviderAndNamesTheSupportedOne() {
        assertThatThrownBy(() -> PipelineCli.execute(new String[] {
                "run", "--catalog", "../catalog/field_catalog.json", "--provider", "gemini"}))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Unknown provider 'gemini'")
                .hasMessageContaining("claude");
    }
}

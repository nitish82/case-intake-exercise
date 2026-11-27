package com.example.caseintake.llm;

import java.time.Duration;

/**
 * The one place that builds a live Claude client the way the pipeline uses it: with retries, a gap between calls, and
 * every exchange recorded to fixtures. The command line and the server's "add document" both use it, so they cannot drift.
 */
public final class ClaudeClients {

    public static final String DEFAULT_MODEL = "claude-haiku-5-5";
    public static final String KEY_VARIABLE = "ANTHROPIC_API_KEY";
    public static final long DEFAULT_INTERVAL_MS = 1_000;
    private static final int MAX_ATTEMPTS = 6;
    private static final Duration RETRY_BASE_DELAY = Duration.ofSeconds(5);

    private ClaudeClients() {
    }

    /** A Claude client that paces its calls and records every exchange in fixtures. Fails at once if the key is missing. */
    public static LlmClient recording(String model, String apiKey, long intervalMs, FixtureStore fixtures) {
        LlmClient claude = new ClaudeClient(new ClaudeClient.Settings(ClaudeClient.Settings.DEFAULT_BASE_URL, model, apiKey,
                MAX_ATTEMPTS, RETRY_BASE_DELAY, ClaudeClient.Settings.DEFAULT_MAX_TOKENS));
        return new RecordingLlmClient(new PacingLlmClient(claude, Duration.ofMillis(intervalMs)), fixtures);
    }
}

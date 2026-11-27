package com.example.caseintake.web;

import com.example.caseintake.llm.ClaudeClients;
import com.example.caseintake.llm.FixtureStore;
import com.example.caseintake.llm.LlmClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Builds the Claude client from the server's environment. The key is read from ANTHROPIC_API_KEY each time, stays on the
 * server, and is never sent to the browser or written to a file.
 */
@Component
public class ClaudeClientFactory implements LlmClientFactory {

    private final String model;

    public ClaudeClientFactory(@Value("${app.model:" + ClaudeClients.DEFAULT_MODEL + "}") String model) {
        this.model = model;
    }

    @Override
    public boolean available() {
        String key = System.getenv(ClaudeClients.KEY_VARIABLE);
        return key != null && !key.isBlank();
    }

    @Override
    public String model() {
        return "claude/" + model;
    }

    @Override
    public LlmClient create(FixtureStore fixtures) {
        return ClaudeClients.recording(model, System.getenv(ClaudeClients.KEY_VARIABLE), ClaudeClients.DEFAULT_INTERVAL_MS, fixtures);
    }
}

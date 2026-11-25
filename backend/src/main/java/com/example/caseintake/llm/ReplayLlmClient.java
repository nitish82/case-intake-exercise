package com.example.caseintake.llm;

/**
 * Answers from recorded fixtures without any network. Lookup is by exchange id, so the recorded answer is
 * returned even if the prompt differs now; the pipeline then re-validates it against the current catalog.
 */
public class ReplayLlmClient implements LlmClient {

    private final FixtureStore store;
    private final String model;

    public ReplayLlmClient(FixtureStore store, String model) {
        this.store = store;
        this.model = model;
    }

    @Override
    public String complete(LlmRequest request) {
        return store.find(request.exchangeId())
                .map(FixtureStore.Exchange::response)
                .orElseThrow(() -> new MissingFixtureException(request.exchangeId()));
    }

    @Override
    public String model() {
        return model;
    }
}

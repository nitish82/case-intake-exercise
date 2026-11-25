package com.example.caseintake.llm;

/**
 * Answers from recorded fixtures without any network. Lookup is by exchange id, so the recorded answer is
 * returned even if the prompt differs now; the pipeline then re-validates it against the current catalog.
 */
public class ReplayLlmClient implements LlmClient {

    private final FixtureStore store;

    public ReplayLlmClient(FixtureStore store) {
        this.store = store;
    }

    @Override
    public LlmResponse complete(LlmRequest request) {
        FixtureStore.Exchange exchange = store.find(request.exchangeId())
                .orElseThrow(() -> new MissingFixtureException(request.exchangeId()));
        return new LlmResponse(exchange.response(), exchange.model());
    }
}

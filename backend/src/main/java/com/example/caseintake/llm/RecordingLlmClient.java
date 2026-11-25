package com.example.caseintake.llm;

/** Wraps a real client and records every request and response to the fixture store. */
public class RecordingLlmClient implements LlmClient {

    private final LlmClient delegate;
    private final FixtureStore store;

    public RecordingLlmClient(LlmClient delegate, FixtureStore store) {
        this.delegate = delegate;
        this.store = store;
    }

    @Override
    public LlmResponse complete(LlmRequest request) {
        LlmResponse response = delegate.complete(request);
        store.save(new FixtureStore.Exchange(
                request.exchangeId(), response.model(), request.system(), request.user(), response.text(),
                request.attachments().stream().map(LlmRequest.Attachment::describe).toList()));
        return response;
    }
}

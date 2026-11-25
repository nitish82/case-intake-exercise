package com.example.caseintake.llm;

import java.time.Duration;

/** Keeps a minimum gap between calls so a free tier's requests-per-minute limit is not hit in the first place. */
public class PacingLlmClient implements LlmClient {

    private final LlmClient delegate;
    private final long minGapMillis;
    private long lastCallStart;

    public PacingLlmClient(LlmClient delegate, Duration minGap) {
        this.delegate = delegate;
        this.minGapMillis = minGap.toMillis();
    }

    @Override
    public synchronized LlmResponse complete(LlmRequest request) {
        long wait = lastCallStart + minGapMillis - System.currentTimeMillis();
        if (lastCallStart > 0 && wait > 0) {
            try {
                Thread.sleep(wait);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new LlmException("Interrupted while pacing requests", e);
            }
        }
        lastCallStart = System.currentTimeMillis();
        return delegate.complete(request);
    }
}

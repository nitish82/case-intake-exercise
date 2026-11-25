package com.example.caseintake.llm;

/** The language model behind the pipeline. Providers implement this; switching is a configuration change. */
public interface LlmClient {

    /** Sends one request and returns the model's raw text answer (JSON text for this pipeline). */
    String complete(LlmRequest request);

    /** Provider and model that produce the answers, written as provider/model. */
    String model();
}

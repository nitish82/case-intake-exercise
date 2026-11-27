package com.example.caseintake.web;

import com.example.caseintake.llm.FixtureStore;
import com.example.caseintake.llm.LlmClient;

/** Makes the model client the server uses to process a document added from the screen. Tests replace it with a stub. */
public interface LlmClientFactory {

    /** Whether documents can be processed now, for example whether an API key is set. */
    boolean available();

    /** The model that will be used, written as provider/model. */
    String model();

    /** A client that records every exchange in the given fixtures. Throws IllegalStateException when not available. */
    LlmClient create(FixtureStore fixtures);
}

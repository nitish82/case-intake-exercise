package com.example.caseintake.llm;

/** A provider call failed and could not be recovered by retrying. */
public class LlmException extends RuntimeException {

    public LlmException(String message) {
        super(message);
    }

    public LlmException(String message, Throwable cause) {
        super(message, cause);
    }
}

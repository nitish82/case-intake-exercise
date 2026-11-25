package com.example.caseintake.pipeline;

/** A document could not be extracted. */
public class ExtractionException extends RuntimeException {

    public ExtractionException(String message, Throwable cause) {
        super(message, cause);
    }
}

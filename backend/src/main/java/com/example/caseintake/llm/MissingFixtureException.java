package com.example.caseintake.llm;

/** Replay was asked for an exchange that was never recorded. */
public class MissingFixtureException extends RuntimeException {

    public MissingFixtureException(String exchangeId) {
        super("No recorded fixture for exchange " + exchangeId);
    }
}

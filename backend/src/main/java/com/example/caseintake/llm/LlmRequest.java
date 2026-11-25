package com.example.caseintake.llm;

/**
 * One request to the model.
 *
 * @param exchangeId names the exchange, for example a document id. Fixtures are stored and found by this id,
 *                   not by the prompt text, so a recording stays usable when the catalog (and so the prompt) changes.
 * @param system     instructions for the model
 * @param user       the document and the task
 */
public record LlmRequest(String exchangeId, String system, String user) {
}

package com.example.caseintake.llm;

/**
 * A model answer.
 *
 * @param text  the raw answer text
 * @param model provider and model that produced it, written as provider/model
 */
public record LlmResponse(String text, String model) {
}

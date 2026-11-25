package com.example.caseintake.pipeline;

import com.example.caseintake.catalog.Catalog;
import com.example.caseintake.llm.LlmClient;
import com.example.caseintake.llm.LlmRequest;
import com.example.caseintake.llm.LlmResponse;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** Extracts one document: builds the prompt, calls the model, parses the answer and assembles the output. */
public class Extractor {

    private static final int MAX_PARSE_ATTEMPTS = 2;
    private static final String NO_MODEL_USED = "none";
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final LlmClient llm;
    private final PromptBuilder prompts;
    private final ResultAssembler assembler;

    public Extractor(Catalog catalog, LlmClient llm) {
        this.llm = llm;
        this.prompts = new PromptBuilder(catalog);
        this.assembler = new ResultAssembler(catalog);
    }

    public ObjectNode extract(String documentId, String documentText) {
        if (documentText.isBlank()) {
            return assembler.unsupportedDocument(documentId, NO_MODEL_USED, "the document has no text");
        }
        LlmRequest request = prompts.request(documentId, documentText);
        LlmResponse response = askUntilParsable(request);
        return assembler.assemble(documentId, documentText, parsed(response), response.model());
    }

    private static JsonNode parsed(LlmResponse response) {
        try {
            return parse(response.text());
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("A response that parsed once no longer parses", e);
        }
    }

    /** A document the pipeline cannot read (for example an image-only PDF). No model is called. */
    public ObjectNode unsupported(String documentId, String reason) {
        return assembler.unsupportedDocument(documentId, NO_MODEL_USED, reason);
    }

    private LlmResponse askUntilParsable(LlmRequest request) {
        JsonProcessingException last = null;
        for (int attempt = 1; attempt <= MAX_PARSE_ATTEMPTS; attempt++) {
            LlmResponse response = llm.complete(request);
            try {
                parse(response.text());
                return response;
            } catch (JsonProcessingException e) {
                last = e;
            }
        }
        throw new ExtractionException("The model did not return valid JSON for " + request.exchangeId()
                + " after " + MAX_PARSE_ATTEMPTS + " attempts", last);
    }

    /** Models sometimes wrap JSON in a markdown fence. Strip it; anything else must parse as it is. */
    static JsonNode parse(String raw) throws JsonProcessingException {
        String text = raw.strip();
        if (text.startsWith("```")) {
            int firstNewline = text.indexOf('\n');
            int lastFence = text.lastIndexOf("```");
            if (firstNewline > 0 && lastFence > firstNewline) {
                text = text.substring(firstNewline + 1, lastFence).strip();
            }
        }
        JsonNode node = MAPPER.readTree(text);
        if (node == null || !node.isObject()) {
            throw new com.fasterxml.jackson.core.JsonParseException(null, "expected a JSON object");
        }
        return node;
    }
}

package com.example.caseintake.pipeline;

import com.example.caseintake.catalog.Catalog;
import com.example.caseintake.llm.LlmClient;
import com.example.caseintake.llm.LlmRequest;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** Extracts one document: builds the prompt, calls the model, parses the answer and assembles the output. */
public class Extractor {

    private static final int MAX_PARSE_ATTEMPTS = 2;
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
            return assembler.unsupportedDocument(documentId, llm.model(), "the document has no text");
        }
        LlmRequest request = prompts.request(documentId, documentText);
        JsonNode answer = askUntilParsable(request);
        return assembler.assemble(documentId, documentText, answer, llm.model());
    }

    private JsonNode askUntilParsable(LlmRequest request) {
        JsonProcessingException last = null;
        for (int attempt = 1; attempt <= MAX_PARSE_ATTEMPTS; attempt++) {
            String raw = llm.complete(request);
            try {
                return parse(raw);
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

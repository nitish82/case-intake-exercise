package com.example.caseintake.pipeline;

import com.example.caseintake.catalog.Catalog;
import com.example.caseintake.catalog.ValueValidator;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Turns the model's answer into the output document. The catalog decides which fields exist and what is valid.
 * A value is kept only if it passes the catalog and at least one of its quotes is found in the text; otherwise
 * the field becomes unknown with a note that says why. Nothing is repaired silently.
 */
public final class ResultAssembler {

    public static final String STATUS_EXTRACTED = "extracted";
    public static final String STATUS_UNKNOWN = "unknown";
    public static final String STATUS_CONFLICT = "conflict";
    public static final String CONFIDENCE_LOW = "low";

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final Catalog catalog;

    public ResultAssembler(Catalog catalog) {
        this.catalog = catalog;
    }

    public ObjectNode assemble(String documentId, String documentText, JsonNode modelAnswer, String modelName) {
        QuoteLocator locator = new QuoteLocator(documentText);
        ObjectNode out = MAPPER.createObjectNode();
        out.put("document_id", documentId);
        out.put("catalog_version", catalog.catalogVersion());
        out.put("model", modelName);

        ArrayNode flags = out.putArray("flags");
        for (JsonNode flag : modelAnswer.path("flags")) {
            if (flag.isTextual() && !flag.asText().isBlank()) {
                flags.add(flag.asText());
            }
        }

        ArrayNode cases = out.putArray("cases");
        int index = 0;
        for (JsonNode modelCase : modelAnswer.path("cases")) {
            cases.add(assembleCase(index++, modelCase, locator));
        }
        return out;
    }

    public ObjectNode unsupportedDocument(String documentId, String modelName, String reason) {
        ObjectNode out = MAPPER.createObjectNode();
        out.put("document_id", documentId);
        out.put("catalog_version", catalog.catalogVersion());
        out.put("model", modelName);
        out.putArray("flags").add("unsupported_format").add(reason);
        out.putArray("cases");
        return out;
    }

    private ObjectNode assembleCase(int index, JsonNode modelCase, QuoteLocator locator) {
        ObjectNode result = MAPPER.createObjectNode();
        result.put("case_index", index);
        String label = modelCase.path("label").asText("");
        if (!label.isBlank()) {
            result.put("label", label);
        }
        ObjectNode fields = result.putObject("fields");
        JsonNode modelFields = modelCase.path("fields");
        for (Catalog.FieldDef field : catalog.fields()) {
            fields.set(field.id(), assembleField(field, modelFields.path(field.id()), locator));
        }
        return result;
    }

    private ObjectNode assembleField(Catalog.FieldDef field, JsonNode answer, QuoteLocator locator) {
        if (answer.isMissingNode() || !answer.isObject()) {
            return unknown("No value was found for this field. It may have been added after this report was processed.");
        }
        String status = answer.path("status").asText("");
        return switch (status) {
            case STATUS_EXTRACTED -> extracted(field, answer, locator);
            case STATUS_CONFLICT -> conflict(answer);
            case STATUS_UNKNOWN -> unknown(answer.path("note").asText(null));
            default -> unknown("This value could not be used because the result was incomplete.");
        };
    }

    private ObjectNode extracted(Catalog.FieldDef field, JsonNode answer, QuoteLocator locator) {
        JsonNode value = answer.get("value");
        Optional<String> problem = ValueValidator.problem(field, value);
        if (problem.isPresent()) {
            return unknown("The extracted value " + value + " was not used: " + problem.get() + ".");
        }
        ArrayNode provenance = MAPPER.createArrayNode();
        List<String> missing = new ArrayList<>();
        boolean adjusted = false;
        for (JsonNode quote : answer.path("quotes")) {
            Optional<QuoteLocator.Span> span = quote.isTextual() ? locator.find(quote.asText()) : Optional.empty();
            boolean repaired = false;
            if (span.isEmpty() && quote.isTextual()) {
                // Not an exact copy. Accept it only if the same words are in order in one short stretch of the
                // document, and then show the document's own wording instead of the model's.
                span = locator.findApproximate(quote.asText());
                repaired = span.isPresent();
            }
            if (span.isPresent()) {
                ObjectNode p = provenance.addObject();
                p.put("quote", repaired ? locator.textOf(span.get()) : quote.asText());
                p.put("start", span.get().start());
                p.put("end", span.get().end());
                adjusted |= repaired;
            } else {
                missing.add(quote.asText());
            }
        }
        if (provenance.isEmpty()) {
            return unknown("The extracted value " + value + " was not used because its supporting quote could not be found in the report.");
        }
        ObjectNode result = MAPPER.createObjectNode();
        result.put("status", STATUS_EXTRACTED);
        result.set("value", value);
        String note = answer.path("note").asText("");
        String confidence = answer.path("confidence").asText("");
        if (!catalog.confidenceLevels().contains(confidence)) {
            note = join(note, "No confidence was given, so it was set to low.");
            confidence = CONFIDENCE_LOW;
        }
        if (adjusted) {
            confidence = oneStepLower(confidence);
            note = join(note, "The quote did not match the report word for word. It was matched to the report's own wording and the confidence was lowered one step.");
        }
        result.put("confidence", confidence);
        result.set("provenance", provenance);
        if (!missing.isEmpty()) {
            note = join(note, "Some quotes could not be found in the report and were left out.");
        }
        if (!note.isBlank()) {
            result.put("note", note);
        }
        return result;
    }

    private String oneStepLower(String confidence) {
        List<String> levels = catalog.confidenceLevels();
        int at = levels.indexOf(confidence);
        return at < 0 ? confidence : levels.get(Math.min(at + 1, levels.size() - 1));
    }

    private static ObjectNode conflict(JsonNode answer) {
        ObjectNode result = MAPPER.createObjectNode();
        result.put("status", STATUS_CONFLICT);
        String note = answer.path("note").asText("");
        result.put("note", note.isBlank() ? "The report gives conflicting values." : note);
        return result;
    }

    private static ObjectNode unknown(String note) {
        ObjectNode result = MAPPER.createObjectNode();
        result.put("status", STATUS_UNKNOWN);
        if (note != null && !note.isBlank()) {
            result.put("note", note);
        }
        return result;
    }

    private static String join(String a, String b) {
        return a == null || a.isBlank() ? b : a + "; " + b;
    }
}

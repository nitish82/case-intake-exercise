package com.example.caseintake.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Keeps a reviewer's decisions, one file per document: { "cases": { "<caseIndex>": { "<fieldId>": decision } } }.
 * They live beside, not inside, the pipeline output, so out/ is never changed by reviewing.
 */
@Component
public class ReviewStore {

    private static final String JSON_EXTENSION = ".json";
    private static final String CASES = "cases";

    private final Path directory;
    private final ObjectMapper mapper;

    public ReviewStore(AppProperties properties, ObjectMapper mapper) {
        this.directory = properties.reviews();
        this.mapper = mapper.copy().enable(SerializationFeature.INDENT_OUTPUT);
    }

    /** All decisions for a document. Empty cases when it was never reviewed. */
    public synchronized ObjectNode load(String documentId) {
        Path file = file(documentId);
        try {
            if (Files.exists(file)) {
                return (ObjectNode) mapper.readTree(file.toFile());
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read " + file, e);
        }
        ObjectNode empty = mapper.createObjectNode();
        empty.putObject(CASES);
        return empty;
    }

    /** Records a decision. A null decision clears any earlier one. Returns the document's decisions afterwards. */
    public synchronized ObjectNode save(String documentId, int caseIndex, String fieldId, ObjectNode decision) {
        ObjectNode all = load(documentId);
        ObjectNode cases = (ObjectNode) all.get(CASES);
        ObjectNode forCase = cases.has(String.valueOf(caseIndex))
                ? (ObjectNode) cases.get(String.valueOf(caseIndex))
                : cases.putObject(String.valueOf(caseIndex));
        if (decision == null) {
            forCase.remove(fieldId);
        } else {
            forCase.set(fieldId, decision);
        }
        try {
            Files.createDirectories(directory);
            Files.writeString(file(documentId), mapper.writeValueAsString(all) + "\n");
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot write review for " + documentId, e);
        }
        return all;
    }

    /** Number of fields that have a decision, across all cases. */
    public static int reviewedCount(JsonNode reviews, java.util.Set<String> catalogFieldIds) {
        int count = 0;
        for (JsonNode forCase : reviews.path(CASES)) {
            for (String id : (Iterable<String>) forCase::fieldNames) {
                if (catalogFieldIds.contains(id)) {
                    count++;
                }
            }
        }
        return count;
    }

    private Path file(String documentId) {
        if (!documentId.matches("[A-Za-z0-9_-]+")) {
            throw new IllegalArgumentException("Unsafe document id: " + documentId);
        }
        return directory.resolve(documentId + JSON_EXTENSION);
    }
}

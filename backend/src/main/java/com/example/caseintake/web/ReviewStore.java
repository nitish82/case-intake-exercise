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
import java.nio.file.StandardCopyOption;

/**
 * Keeps a reviewer's decisions, one file per document: { "cases": { "<caseIndex>": { "<fieldId>": decision } } }.
 * They live beside, not inside, the pipeline output, so out/ is never changed by reviewing.
 *
 * <p>Several reviewers can use one server at once. Every change is a read, change and write done under one lock, so two
 * reviewers working on different fields never undo each other. A file is written to a temporary name and then renamed, so
 * a crash never leaves a half-written file. Two reviewers on the same field are caught when a caller says which decision
 * it was looking at ({@code basedOn}): if the field changed since, the save is refused instead of overwriting.
 */
@Component
public class ReviewStore {

    /** What a caller passes as basedOn when it saw no decision on the field. */
    public static final String NO_DECISION = "";

    private static final String JSON_EXTENSION = ".json";
    private static final String CASES = "cases";
    private static final String REVIEWED_AT = "reviewed_at";

    /** The field was changed by someone else after the caller last looked at it. */
    public static class ConflictException extends RuntimeException {
        private final transient JsonNode current;

        public ConflictException(String message, JsonNode current) {
            super(message);
            this.current = current;
        }

        /** The decision now on the field, or null if it was cleared. */
        public JsonNode current() {
            return current;
        }
    }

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

    /**
     * Records a decision. A null decision clears any earlier one. When basedOn is not null it must be the reviewed_at of
     * the decision the caller saw on this field (NO_DECISION if it saw none), otherwise the save is refused.
     * Returns the document's decisions afterwards.
     */
    public synchronized ObjectNode save(String documentId, int caseIndex, String fieldId, ObjectNode decision,
                                        String basedOn) {
        ObjectNode all = load(documentId);
        ObjectNode cases = (ObjectNode) all.get(CASES);
        String key = String.valueOf(caseIndex);
        ObjectNode forCase = cases.has(key) ? (ObjectNode) cases.get(key) : cases.putObject(key);

        JsonNode existing = forCase.get(fieldId);
        if (basedOn != null && !basedOn.equals(stampOf(existing))) {
            throw new ConflictException("This field was changed by someone else after you opened it. "
                    + "The screen has been refreshed with their decision; review it again.", existing);
        }

        if (decision == null) {
            forCase.remove(fieldId);
        } else {
            forCase.set(fieldId, decision);
        }
        write(documentId, all);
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

    private static String stampOf(JsonNode decision) {
        return decision == null ? NO_DECISION : decision.path(REVIEWED_AT).asText(NO_DECISION);
    }

    private void write(String documentId, ObjectNode all) {
        Path target = file(documentId);
        Path temporary = directory.resolve(documentId + JSON_EXTENSION + ".tmp");
        try {
            Files.createDirectories(directory);
            Files.writeString(temporary, mapper.writeValueAsString(all) + "\n");
            Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot write review for " + documentId, e);
        }
    }

    private Path file(String documentId) {
        if (!documentId.matches("[A-Za-z0-9_-]+")) {
            throw new IllegalArgumentException("Unsafe document id: " + documentId);
        }
        return directory.resolve(documentId + JSON_EXTENSION);
    }
}

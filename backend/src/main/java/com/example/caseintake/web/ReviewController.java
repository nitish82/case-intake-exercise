package com.example.caseintake.web;

import com.example.caseintake.catalog.Catalog;
import com.example.caseintake.catalog.ValueValidator;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/** Records a reviewer's decision on one field: accept it, reject it, edit it, or clear the decision. */
@RestController
@RequestMapping("/api/documents/{id}/cases/{caseIndex}/fields/{fieldId}")
public class ReviewController {

    static final String ACCEPT = "accept";
    static final String REJECT = "reject";
    static final String EDIT = "edit";
    static final String CLEAR = "clear";

    /**
     * The body of a PATCH. value is needed only for edit and is checked against the catalog. basedOn is optional: the
     * reviewed_at of the decision the reviewer was looking at ("" if none), so a change made by someone else in the
     * meantime is refused (409) instead of being overwritten.
     */
    public record ReviewRequest(String action, JsonNode value, String basedOn) {
    }

    /** The decision now in force (null after clear) and how far the document's review has got. */
    public record ReviewResult(JsonNode review, int reviewedFields, int totalFields) {
    }

    private final DocumentRepository repository;
    private final ReviewStore store;
    private final ObjectMapper mapper;

    public ReviewController(DocumentRepository repository, ReviewStore store, ObjectMapper mapper) {
        this.repository = repository;
        this.store = store;
        this.mapper = mapper;
    }

    @PatchMapping
    public ReviewResult review(@PathVariable String id, @PathVariable int caseIndex, @PathVariable String fieldId,
                               @RequestBody ReviewRequest request) {
        DocumentRepository.Entry entry = repository.find(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No document " + id));
        int cases = entry.extraction().path("cases").size();
        if (caseIndex < 0 || caseIndex >= cases) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No case " + caseIndex + " in " + id);
        }
        Catalog catalog = repository.catalogModel();
        Catalog.FieldDef field = catalog.field(fieldId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No field " + fieldId + " in the catalog"));

        ObjectNode decision = decision(field, request);
        ObjectNode all;
        try {
            all = store.save(id, caseIndex, fieldId, decision, request.basedOn());
        } catch (ReviewStore.ConflictException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, e.getMessage());
        }

        Set<String> fieldIds = catalog.fields().stream().map(Catalog.FieldDef::id).collect(Collectors.toSet());
        return new ReviewResult(decision, ReviewStore.reviewedCount(all, fieldIds), cases * catalog.fields().size());
    }

    /** Builds the decision to store, or null for clear. Bad input is a 400 with the reason. */
    private ObjectNode decision(Catalog.FieldDef field, ReviewRequest request) {
        String action = request.action() == null ? "" : request.action();
        return switch (action) {
            case CLEAR -> null;
            case ACCEPT, REJECT -> stamp(action, null);
            case EDIT -> {
                Optional<String> problem = ValueValidator.problem(field, request.value());
                if (problem.isPresent()) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                            "That value can't be saved for " + field.label() + ": " + problem.get() + ".");
                }
                yield stamp(action, request.value());
            }
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "action must be accept, reject, edit or clear");
        };
    }

    private ObjectNode stamp(String action, JsonNode value) {
        ObjectNode decision = mapper.createObjectNode();
        decision.put("action", action);
        if (value != null) {
            decision.set("value", value);
        }
        decision.put("reviewed_at", Instant.now().toString());
        return decision;
    }
}

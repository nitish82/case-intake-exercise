package com.example.caseintake.web;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

/** Read-only API the review UI talks to. */
@RestController
@RequestMapping("/api")
public class ApiController {

    /** One row of the document list. */
    public record DocumentSummary(String id, String title, int caseCount, List<String> flags) {
    }

    /** A document's text with its extraction. */
    public record DocumentDetail(String id, String text, JsonNode extraction) {
    }

    private final DocumentRepository repository;

    public ApiController(DocumentRepository repository) {
        this.repository = repository;
    }

    @GetMapping("/catalog")
    public JsonNode catalog() {
        return repository.catalog();
    }

    @GetMapping("/documents")
    public List<DocumentSummary> documents() {
        return repository.ids().stream()
                .map(id -> repository.find(id).orElse(null))
                .filter(entry -> entry != null)
                .map(ApiController::summary)
                .toList();
    }

    @GetMapping("/documents/{id}")
    public DocumentDetail document(@PathVariable String id) {
        DocumentRepository.Entry entry = repository.find(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No document " + id));
        return new DocumentDetail(entry.id(), entry.text(), entry.extraction());
    }

    private static DocumentSummary summary(DocumentRepository.Entry entry) {
        List<String> flags = new java.util.ArrayList<>();
        entry.extraction().path("flags").forEach(f -> flags.add(f.asText()));
        return new DocumentSummary(entry.id(), DocumentTitle.of(entry.text()),
                entry.extraction().path("cases").size(), flags);
    }
}

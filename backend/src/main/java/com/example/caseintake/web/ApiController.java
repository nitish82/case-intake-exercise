package com.example.caseintake.web;

import com.example.caseintake.catalog.Catalog;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** Read-only side of the API the review UI talks to. Review decisions are written by ReviewController. */
@RestController
@RequestMapping("/api")
public class ApiController {

    static final String NO_TEXT_TITLE = "(no text: image-only PDF)";

    /** One row of the document list, with how far the review has got. */
    public record DocumentSummary(String id, String title, int caseCount, List<String> flags,
                                  int reviewedFields, int totalFields, boolean added) {
    }

    /** A document's text with its extraction and the reviewer's decisions so far. */
    public record DocumentDetail(String id, String text, JsonNode extraction, JsonNode reviews) {
    }

    private final DocumentRepository repository;
    private final ReviewStore reviews;

    public ApiController(DocumentRepository repository, ReviewStore reviews) {
        this.repository = repository;
        this.reviews = reviews;
    }

    @GetMapping("/catalog")
    public JsonNode catalog() {
        return repository.catalog();
    }

    @GetMapping("/documents")
    public List<DocumentSummary> documents() {
        Catalog catalog = repository.catalogModel();
        Set<String> fieldIds = catalog.fields().stream().map(Catalog.FieldDef::id).collect(Collectors.toSet());
        return repository.ids().stream()
                .map(id -> repository.find(id).orElse(null))
                .filter(entry -> entry != null)
                .map(entry -> summary(entry, catalog, fieldIds))
                .toList();
    }

    @GetMapping("/documents/{id}")
    public DocumentDetail document(@PathVariable String id) {
        DocumentRepository.Entry entry = repository.find(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No document " + id));
        return new DocumentDetail(entry.id(), entry.text(), entry.extraction(), reviews.load(id));
    }

    /** The document as it came, when it came as a PDF: the thing to check a transcription against. */
    @GetMapping(value = "/documents/{id}/original", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> original(@PathVariable String id) throws IOException {
        Path pdf = repository.originalPdf(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No original PDF for " + id));
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"" + id + ".pdf\"")
                .body(Files.readAllBytes(pdf));
    }

    /** Just the reviewer's decisions, so a screen can pick up other reviewers' changes without reloading the text. */
    @GetMapping("/documents/{id}/reviews")
    public JsonNode reviews(@PathVariable String id) {
        repository.find(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No document " + id));
        return reviews.load(id);
    }

    /** Groups of documents that describe the same case. */
    @GetMapping("/duplicates")
    public JsonNode duplicates() {
        return repository.duplicates();
    }

    private DocumentSummary summary(DocumentRepository.Entry entry, Catalog catalog, Set<String> fieldIds) {
        List<String> flags = new ArrayList<>();
        entry.extraction().path("flags").forEach(f -> flags.add(f.asText()));
        int cases = entry.extraction().path("cases").size();
        String title = entry.text().isBlank() ? NO_TEXT_TITLE : DocumentTitle.of(entry.text());
        return new DocumentSummary(entry.id(), title, cases, flags,
                ReviewStore.reviewedCount(reviews.load(entry.id()), fieldIds), cases * catalog.fields().size(), entry.added());
    }
}

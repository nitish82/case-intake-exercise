package com.example.caseintake.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/** Reads the committed outputs and their source documents from disk on every request. No database. */
@Component
public class DocumentRepository {

    private static final String ID_PATTERN = "[A-Za-z0-9_-]+";
    private static final String JSON_EXTENSION = ".json";
    private static final String TEXT_EXTENSION = ".txt";

    /** A document and the extraction made from it. */
    public record Entry(String id, String text, JsonNode extraction) {
    }

    private final AppProperties properties;
    private final ObjectMapper mapper;

    public DocumentRepository(AppProperties properties, ObjectMapper mapper) {
        this.properties = properties;
        this.mapper = mapper;
    }

    public JsonNode catalog() {
        return readJson(properties.catalog());
    }

    public List<String> ids() {
        try (Stream<Path> files = Files.list(properties.out())) {
            return files.map(p -> p.getFileName().toString())
                    .filter(n -> n.endsWith(JSON_EXTENSION))
                    .map(n -> n.substring(0, n.length() - JSON_EXTENSION.length()))
                    .filter(n -> n.matches(ID_PATTERN))
                    .sorted()
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot list " + properties.out(), e);
        }
    }

    public Optional<Entry> find(String id) {
        if (!id.matches(ID_PATTERN)) {
            return Optional.empty();
        }
        Path extraction = properties.out().resolve(id + JSON_EXTENSION);
        Path text = properties.documents().resolve(id + TEXT_EXTENSION);
        if (!Files.exists(extraction) || !Files.exists(text)) {
            return Optional.empty();
        }
        return Optional.of(new Entry(id, readText(text), readJson(extraction)));
    }

    private JsonNode readJson(Path file) {
        try {
            return mapper.readTree(file.toFile());
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read " + file, e);
        }
    }

    private static String readText(Path file) {
        try {
            return Files.readString(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read " + file, e);
        }
    }
}

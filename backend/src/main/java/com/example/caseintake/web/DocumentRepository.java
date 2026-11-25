package com.example.caseintake.web;

import com.example.caseintake.catalog.Catalog;
import com.example.caseintake.catalog.CatalogLoader;
import com.example.caseintake.pipeline.DuplicateDetector;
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
    private static final String STRETCH_FOLDER = "stretch";
    private static final String TRANSCRIBED_FOLDER = "transcribed";

    /** A document and the extraction made from it. text is empty for a document with no text file (an image-only PDF). */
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

    public Catalog catalogModel() {
        return CatalogLoader.load(properties.catalog());
    }

    /** Groups of documents that describe the same case, or no groups when the pipeline wrote none. */
    public JsonNode duplicates() {
        Path file = properties.out().resolve(DuplicateDetector.OUTPUT_FILE);
        return Files.exists(file) ? readJson(file) : mapper.createObjectNode().set("groups", mapper.createArrayNode());
    }

    public List<String> ids() {
        try (Stream<Path> files = Files.list(properties.out())) {
            return files.map(p -> p.getFileName().toString())
                    .filter(n -> n.endsWith(JSON_EXTENSION))
                    .map(n -> n.substring(0, n.length() - JSON_EXTENSION.length()))
                    .filter(n -> n.matches(ID_PATTERN))
                    .filter(n -> !n.equals(DuplicateDetector.OUTPUT_FILE.replace(JSON_EXTENSION, "")))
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
        if (!Files.exists(extraction)) {
            return Optional.empty();
        }
        String text = textFile(id).map(DocumentRepository::readText).orElse("");
        return Optional.of(new Entry(id, text, readJson(extraction)));
    }

    /** The text file: one that came with the document, or else a model's transcription of its image-only PDF. */
    private Optional<Path> textFile(String id) {
        Path stretch = properties.documents().resolve(STRETCH_FOLDER);
        return Stream.of(properties.documents(), stretch,
                        properties.documents().resolve(TRANSCRIBED_FOLDER), stretch.resolve(TRANSCRIBED_FOLDER))
                .map(dir -> dir.resolve(id + TEXT_EXTENSION))
                .filter(Files::exists)
                .findFirst();
    }

    /** The original PDF of a document, if one came with it, so a reviewer can check a transcription against it. */
    public Optional<Path> originalPdf(String id) {
        if (!id.matches(ID_PATTERN)) {
            return Optional.empty();
        }
        return Stream.of(properties.documents(), properties.documents().resolve(STRETCH_FOLDER))
                .map(dir -> dir.resolve(id + ".pdf"))
                .filter(Files::exists)
                .findFirst();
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

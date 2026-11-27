package com.example.caseintake.web;

import com.example.caseintake.catalog.Catalog;
import com.example.caseintake.llm.FixtureStore;
import com.example.caseintake.llm.LlmClient;
import com.example.caseintake.llm.LlmException;
import com.example.caseintake.pipeline.ExtractionException;
import com.example.caseintake.pipeline.Extractor;
import com.example.caseintake.pipeline.PipelineRunner;
import com.example.caseintake.pipeline.Transcriber;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Adds a document from the screen and runs the same pipeline the command line runs on it: a PDF is first read by the
 * model into text, then the text is extracted against the catalog. Everything is written under the uploads folder
 * (documents/, out/, fixtures/ inside it), never into the committed folders, so the submitted outputs and their replay
 * are untouched. Requests are handled one at a time.
 */
@Component
public class UploadService {

    /** What the screen needs to open the new document. */
    public record Uploaded(String id, String model, int caseCount, List<String> flags) {
    }

    static final String ID_PATTERN = "[A-Za-z0-9_-]{1,40}";
    private static final String AUTO_ID_PREFIX = "U";
    private static final String TEXT_EXTENSION = ".txt";
    private static final String PDF_EXTENSION = ".pdf";
    private static final String TRANSCRIBED_FOLDER = "transcribed";
    private static final char BYTE_ORDER_MARK = '﻿';
    private static final ObjectMapper MAPPER = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);
    private static final Logger LOG = LoggerFactory.getLogger(UploadService.class);

    private final AppProperties properties;
    private final DocumentRepository repository;
    private final LlmClientFactory llmFactory;

    public UploadService(AppProperties properties, DocumentRepository repository, LlmClientFactory llmFactory) {
        this.properties = properties;
        this.repository = repository;
        this.llmFactory = llmFactory;
    }

    /**
     * Adds one document, given either as pasted text or as a .txt or .pdf file. An empty requestedId picks the next free
     * id (U01, U02, ...). Refusals are HTTP errors with a reason the screen can show.
     */
    public synchronized Uploaded add(String requestedId, String fileName, byte[] file, String pastedText) {
        boolean pasted = pastedText != null && !pastedText.isBlank();
        boolean pdf = !pasted && fileName != null && fileName.toLowerCase(Locale.ROOT).endsWith(PDF_EXTENSION);
        boolean textFile = !pasted && fileName != null && fileName.toLowerCase(Locale.ROOT).endsWith(TEXT_EXTENSION);
        if (!pasted && (file == null || file.length == 0)) {
            throw refuse(HttpStatus.BAD_REQUEST, "Choose a .txt or .pdf file, or paste the text of the report.");
        }
        if (!pasted && !pdf && !textFile) {
            throw refuse(HttpStatus.BAD_REQUEST, "Only .txt and .pdf files can be added.");
        }
        String id = chooseId(requestedId);
        if (!llmFactory.available()) {
            LOG.warn("A report was sent to be added, but no model key is set. Set ANTHROPIC_API_KEY for the server and restart it.");
            throw refuse(HttpStatus.SERVICE_UNAVAILABLE,
                    "Adding reports isn't available on this server yet. An administrator needs to connect the AI service.");
        }
        LlmClient llm = llmFactory.create(new FixtureStore(properties.uploads().resolve("fixtures")));

        Path documents = properties.uploads().resolve("documents");
        List<Path> written = new ArrayList<>();
        try {
            Files.createDirectories(documents);
            String text;
            boolean transcribed = false;
            if (pdf) {
                Path pdfFile = documents.resolve(id + PDF_EXTENSION);
                Files.write(pdfFile, file);
                written.add(pdfFile);
                text = new Transcriber(llm).transcribe(id, pdfFile);
                Path folder = Files.createDirectories(documents.resolve(TRANSCRIBED_FOLDER));
                written.add(write(folder.resolve(id + TEXT_EXTENSION), text));
                transcribed = true;
            } else {
                text = normalise(pasted ? pastedText : new String(file, StandardCharsets.UTF_8));
                written.add(write(documents.resolve(id + TEXT_EXTENSION), text));
            }

            Catalog catalog = repository.catalogModel();
            ObjectNode result = new Extractor(catalog, llm).extract(id, text);
            if (transcribed) {
                ((ArrayNode) result.get("flags")).add(PipelineRunner.TRANSCRIBED_FLAG);
            }
            Path out = Files.createDirectories(properties.uploads().resolve("out"));
            write(out.resolve(id + ".json"), MAPPER.writeValueAsString(result) + "\n");

            List<String> flags = new ArrayList<>();
            result.path("flags").forEach(f -> flags.add(f.asText()));
            return new Uploaded(id, result.path("model").asText(), result.path("cases").size(), flags);
        } catch (LlmException | ExtractionException e) {
            removeQuietly(written);
            LOG.error("The model could not process added report {}: {}", id, e.getMessage());
            throw refuse(HttpStatus.BAD_GATEWAY, "The report couldn't be processed right now. Please try again in a few minutes.");
        } catch (IOException e) {
            removeQuietly(written);
            throw new UncheckedIOException("Cannot store the added document", e);
        }
    }

    private String chooseId(String requestedId) {
        String id = requestedId == null ? "" : requestedId.strip();
        if (id.isEmpty()) {
            for (int n = 1; ; n++) {
                String candidate = AUTO_ID_PREFIX + (n < 10 ? "0" : "") + n;
                if (!repository.exists(candidate)) {
                    return candidate;
                }
            }
        }
        if (!id.matches(ID_PATTERN)) {
            throw refuse(HttpStatus.BAD_REQUEST, "Report IDs can use up to 40 letters, numbers, hyphens or underscores.");
        }
        if (repository.exists(id)) {
            throw refuse(HttpStatus.CONFLICT, "A report with the ID " + id + " already exists. Choose another ID.");
        }
        return id;
    }

    /** Plain line endings, no byte order mark, so quote positions count exactly what the screen shows. */
    private static String normalise(String text) {
        String t = text.replace("\r\n", "\n").replace('\r', '\n');
        return t.isEmpty() || t.charAt(0) != BYTE_ORDER_MARK ? t : t.substring(1);
    }

    private static Path write(Path file, String text) throws IOException {
        Files.writeString(file, text, StandardCharsets.UTF_8);
        return file;
    }

    private static void removeQuietly(List<Path> files) {
        for (Path file : files) {
            try {
                Files.deleteIfExists(file);
            } catch (IOException ignored) {
                // A leftover file in the uploads folder only blocks reusing this id; the error already reported matters more.
            }
        }
    }

    private static ResponseStatusException refuse(HttpStatus status, String reason) {
        return new ResponseStatusException(status, reason);
    }
}

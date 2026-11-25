package com.example.caseintake.pipeline;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Runs the extractor over every document in a folder and its stretch/ subfolder, and writes one out/<ID>.json each.
 * A document that exists only as a PDF has no text layer to read, so it is written as unsupported_format with no cases.
 */
public class PipelineRunner {

    static final String STRETCH_FOLDER = "stretch";
    private static final String TEXT_EXTENSION = ".txt";
    private static final String PDF_EXTENSION = ".pdf";
    private static final String PDF_ONLY_REASON = "image-only PDF: there is no text file to read";
    private static final ObjectMapper MAPPER = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);

    /** A document to process. text is null when only a PDF exists. */
    record Source(String id, Path text) {
    }

    private final Extractor extractor;

    public PipelineRunner(Extractor extractor) {
        this.extractor = extractor;
    }

    /**
     * Processes every document. One failing document does not stop the others; all failures are reported together
     * at the end so the run never ends looking complete when it is not. An empty onlyIds means every document.
     */
    public void run(Path documentsDir, Path outDir, Set<String> onlyIds) {
        List<String> failures = new ArrayList<>();
        try {
            Files.createDirectories(outDir);
            for (Source source : sources(documentsDir)) {
                if (!onlyIds.isEmpty() && !onlyIds.contains(source.id())) {
                    continue;
                }
                try {
                    ObjectNode result = source.text() == null
                            ? extractor.unsupported(source.id(), PDF_ONLY_REASON)
                            : extractor.extract(source.id(), Files.readString(source.text(), StandardCharsets.UTF_8));
                    Files.writeString(outDir.resolve(source.id() + ".json"), MAPPER.writeValueAsString(result) + "\n");
                } catch (RuntimeException e) {
                    failures.add(source.id() + ": " + e.getMessage());
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Pipeline I/O failure", e);
        }
        if (!failures.isEmpty()) {
            throw new ExtractionException("Failed documents: " + String.join(" | ", failures), null);
        }
    }

    static List<Source> sources(Path documentsDir) throws IOException {
        List<Source> sources = new ArrayList<>();
        for (Path dir : List.of(documentsDir, documentsDir.resolve(STRETCH_FOLDER))) {
            if (!Files.isDirectory(dir)) {
                continue;
            }
            try (Stream<Path> files = Files.list(dir)) {
                List<Path> all = files.toList();
                for (Path file : all) {
                    String name = file.getFileName().toString();
                    if (name.endsWith(TEXT_EXTENSION)) {
                        sources.add(new Source(stem(name, TEXT_EXTENSION), file));
                    } else if (name.endsWith(PDF_EXTENSION)
                            && all.stream().noneMatch(p -> p.getFileName().toString().equals(stem(name, PDF_EXTENSION) + TEXT_EXTENSION))) {
                        sources.add(new Source(stem(name, PDF_EXTENSION), null));
                    }
                }
            }
        }
        sources.sort(Comparator.comparing(Source::id));
        return sources;
    }

    private static String stem(String name, String extension) {
        return name.substring(0, name.length() - extension.length());
    }
}

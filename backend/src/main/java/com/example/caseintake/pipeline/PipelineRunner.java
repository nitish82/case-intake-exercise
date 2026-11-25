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
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/** Runs the extractor over every .txt in a folder and writes one out/<ID>.json per document. */
public class PipelineRunner {

    private static final String TEXT_EXTENSION = ".txt";
    private static final ObjectMapper MAPPER = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);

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
            for (Path file : textFiles(documentsDir)) {
                String id = file.getFileName().toString().replace(TEXT_EXTENSION, "");
                if (!onlyIds.isEmpty() && !onlyIds.contains(id)) {
                    continue;
                }
                try {
                    String text = Files.readString(file, StandardCharsets.UTF_8);
                    ObjectNode result = extractor.extract(id, text);
                    Files.writeString(outDir.resolve(id + ".json"), MAPPER.writeValueAsString(result) + "\n");
                } catch (RuntimeException e) {
                    failures.add(id + ": " + e.getMessage());
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Pipeline I/O failure", e);
        }
        if (!failures.isEmpty()) {
            throw new ExtractionException("Failed documents: " + String.join(" | ", failures), null);
        }
    }

    private static List<Path> textFiles(Path dir) throws IOException {
        try (Stream<Path> files = Files.list(dir)) {
            return files.filter(p -> p.getFileName().toString().endsWith(TEXT_EXTENSION)).sorted().toList();
        }
    }
}

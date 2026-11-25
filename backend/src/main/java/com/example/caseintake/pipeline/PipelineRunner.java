package com.example.caseintake.pipeline;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Runs the extractor over every document in a folder and its stretch/ subfolder, and writes one out/<ID>.json each.
 * A document that exists only as a PDF has no text to read: if a transcription of it exists (see {@link Transcriber})
 * it is extracted and flagged, otherwise it is written as unsupported_format with no cases.
 */
public class PipelineRunner {

    static final String STRETCH_FOLDER = "stretch";
    /** Added to the output of a document whose text is a model's transcription of an image. */
    public static final String TRANSCRIBED_FLAG = "transcribed_from_image";
    private static final String TEXT_EXTENSION = ".txt";
    private static final String PDF_EXTENSION = ".pdf";
    private static final String PDF_ONLY_REASON = "image-only PDF: there is no text file to read";
    private static final ObjectMapper MAPPER = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);

    /**
     * A document to process. text is null when there is only a PDF with no transcription; pdf is that PDF (when there
     * is one); transcribed says the text is a model's transcription of the PDF rather than a file that came with it.
     */
    record Source(String id, Path text, Path pdf, boolean transcribed) {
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
                    ObjectNode result = process(source);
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

    private ObjectNode process(Source source) throws IOException {
        if (source.text() == null) {
            return extractor.unsupported(source.id(), PDF_ONLY_REASON);
        }
        ObjectNode result = extractor.extract(source.id(), Files.readString(source.text(), StandardCharsets.UTF_8));
        if (source.transcribed()) {
            ((ArrayNode) result.get("flags")).add(TRANSCRIBED_FLAG);
        }
        return result;
    }

    static List<Source> sources(Path documentsDir) throws IOException {
        Path stretch = documentsDir.resolve(STRETCH_FOLDER);
        List<Path> folders = List.of(documentsDir, stretch);
        // Texts that came with the documents, then transcriptions made from PDFs that came without text.
        List<Source> sources = new ArrayList<>();
        Set<String> withText = new HashSet<>();
        for (Path dir : folders) {
            for (Path file : list(dir)) {
                String name = file.getFileName().toString();
                if (name.endsWith(TEXT_EXTENSION)) {
                    String id = stem(name, TEXT_EXTENSION);
                    sources.add(new Source(id, file, pdfFor(folders, id), false));
                    withText.add(id);
                }
            }
        }
        for (Path dir : folders) {
            for (Path file : list(dir.resolve(Transcriber.TRANSCRIBED_FOLDER))) {
                String name = file.getFileName().toString();
                String id = stem(name, TEXT_EXTENSION);
                if (name.endsWith(TEXT_EXTENSION) && withText.add(id)) {
                    sources.add(new Source(id, file, pdfFor(folders, id), true));
                }
            }
        }
        for (Path dir : folders) {
            for (Path file : list(dir)) {
                String name = file.getFileName().toString();
                if (name.endsWith(PDF_EXTENSION) && withText.add(stem(name, PDF_EXTENSION))) {
                    sources.add(new Source(stem(name, PDF_EXTENSION), null, file, false));
                }
            }
        }
        sources.sort(Comparator.comparing(Source::id));
        return sources;
    }

    private static Path pdfFor(List<Path> folders, String id) {
        return folders.stream().map(dir -> dir.resolve(id + PDF_EXTENSION)).filter(Files::exists).findFirst().orElse(null);
    }

    private static List<Path> list(Path dir) throws IOException {
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(dir)) {
            return files.filter(Files::isRegularFile).toList();
        }
    }

    private static String stem(String name, String extension) {
        return name.substring(0, name.length() - extension.length());
    }
}

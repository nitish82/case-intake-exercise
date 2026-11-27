package com.example.caseintake.pipeline;

import com.example.caseintake.llm.LlmClient;
import com.example.caseintake.llm.LlmRequest;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Reads an image-only PDF with a vision model and writes what it sees as a text file, so the rest of the pipeline can
 * treat it like any other document. The result is a transcription by a model, not the original: it is written to a
 * folder of its own (documents/stretch/transcribed/) and the extraction made from it is flagged
 * {@code transcribed_from_image}, so a reviewer knows to check it against the PDF.
 */
public class Transcriber {

    static final String TRANSCRIBED_FOLDER = "transcribed";
    static final String EXCHANGE_SUFFIX = "-transcription";
    private static final String PDF_TYPE = "application/pdf";
    private static final String TEMPLATE_RESOURCE = "/prompts/transcribe.txt";
    private static final String USER_PROMPT = "Transcribe the attached document.";

    private final LlmClient llm;

    public Transcriber(LlmClient llm) {
        this.llm = llm;
    }

    /** Transcribes every document that exists only as a PDF (limited to onlyIds when given). Returns the ids written. */
    public List<String> transcribeMissing(Path documentsDir, Set<String> onlyIds) {
        List<String> written = new ArrayList<>();
        try {
            for (PipelineRunner.Source source : PipelineRunner.sources(documentsDir)) {
                if (source.text() != null || source.pdf() == null) {
                    continue;
                }
                if (!onlyIds.isEmpty() && !onlyIds.contains(source.id())) {
                    continue;
                }
                String text = transcribe(source.id(), source.pdf());
                Path folder = source.pdf().getParent().resolve(TRANSCRIBED_FOLDER);
                Files.createDirectories(folder);
                Files.writeString(folder.resolve(source.id() + ".txt"), text, StandardCharsets.UTF_8);
                written.add(source.id());
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot transcribe in " + documentsDir, e);
        }
        return written;
    }

    /** Reads one PDF with the model and returns the cleaned text. Nothing is written to disk. */
    public String transcribe(String documentId, Path pdf) throws IOException {
        LlmRequest.Attachment file = new LlmRequest.Attachment(pdf.getFileName().toString(), PDF_TYPE, Files.readAllBytes(pdf));
        LlmRequest request = new LlmRequest(documentId + EXCHANGE_SUFFIX, template(), USER_PROMPT, List.of(file), false);
        String text = clean(llm.complete(request).text());
        if (text.isBlank()) {
            throw new ExtractionException("The model returned no text for " + documentId, null);
        }
        return text;
    }

    /**
     * Models sometimes wrap plain text in a markdown fence. Strip that, use plain line endings, drop trailing spaces,
     * and end the file with one newline.
     */
    static String clean(String raw) {
        String text = raw.replace("\r\n", "\n").replace('\r', '\n').strip();
        if (text.startsWith("```")) {
            int firstNewline = text.indexOf('\n');
            int lastFence = text.lastIndexOf("```");
            if (firstNewline > 0 && lastFence > firstNewline) {
                text = text.substring(firstNewline + 1, lastFence).strip();
            }
        }
        StringBuilder out = new StringBuilder();
        for (String line : text.split("\n", -1)) {
            out.append(line.stripTrailing()).append('\n');
        }
        return out.toString();
    }

    private static String template() {
        try (InputStream in = Transcriber.class.getResourceAsStream(TEMPLATE_RESOURCE)) {
            if (in == null) {
                throw new IllegalStateException("Missing prompt template " + TEMPLATE_RESOURCE);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}

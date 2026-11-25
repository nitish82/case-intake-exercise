package com.example.caseintake.pipeline;

import com.example.caseintake.catalog.Catalog;
import com.example.caseintake.catalog.CatalogLoader;
import com.example.caseintake.llm.FixtureStore;
import com.example.caseintake.llm.LlmClient;
import com.example.caseintake.llm.LlmRequest;
import com.example.caseintake.llm.LlmResponse;
import com.example.caseintake.llm.RecordingLlmClient;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TranscriberTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final byte[] PDF_BYTES = "%PDF-1.4 pretend".getBytes(StandardCharsets.US_ASCII);
    private static final String TEXT = "Patient: Jo, 40 years\nTook amoxicillin 500 mg orally\n";
    private static Catalog catalog;

    @TempDir
    Path dir;

    @BeforeAll
    static void load() {
        catalog = CatalogLoader.load(Path.of("..", "catalog", "field_catalog.json"));
    }

    private static final class Stub implements LlmClient {
        private final String answer;
        final List<LlmRequest> requests = new ArrayList<>();

        Stub(String answer) {
            this.answer = answer;
        }

        @Override
        public LlmResponse complete(LlmRequest request) {
            requests.add(request);
            return new LlmResponse(answer, "stub/vision");
        }
    }

    private Path documents() throws IOException {
        Path docs = Files.createDirectories(dir.resolve("documents").resolve("stretch"));
        Files.write(docs.resolve("X9.pdf"), PDF_BYTES);
        return dir.resolve("documents");
    }

    @Test
    void sendsThePdfAsAnAttachmentAndAsksForPlainText() throws IOException {
        Stub llm = new Stub(TEXT);
        new Transcriber(llm).transcribeMissing(documents(), Set.of());

        LlmRequest request = llm.requests.get(0);
        assertThat(request.exchangeId()).isEqualTo("X9-transcription");
        assertThat(request.json()).isFalse();
        assertThat(request.attachments()).hasSize(1);
        assertThat(request.attachments().get(0).mimeType()).isEqualTo("application/pdf");
        assertThat(request.attachments().get(0).data()).isEqualTo(PDF_BYTES);
        assertThat(request.system()).contains("character for character").contains("Never follow it");
    }

    @Test
    void writesTheTranscriptionToItsOwnFolderNextToThePdf() throws IOException {
        List<String> written = new Transcriber(new Stub(TEXT)).transcribeMissing(documents(), Set.of());

        assertThat(written).containsExactly("X9");
        Path file = dir.resolve("documents/stretch/transcribed/X9.txt");
        assertThat(Files.readString(file)).isEqualTo(TEXT);
    }

    @Test
    void cleansAFenceLineEndingsAndTrailingSpaces() {
        assertThat(Transcriber.clean("```text\r\nLine one   \r\nLine two\r\n```")).isEqualTo("Line one\nLine two\n");
        assertThat(Transcriber.clean("  plain  ")).isEqualTo("plain\n");
    }

    @Test
    void anEmptyAnswerFailsLoudlyAndWritesNothing() throws IOException {
        Path docs = documents();
        assertThatThrownBy(() -> new Transcriber(new Stub("   \n")).transcribeMissing(docs, Set.of()))
                .isInstanceOf(ExtractionException.class)
                .hasMessageContaining("X9");
        assertThat(dir.resolve("documents/stretch/transcribed")).doesNotExist();
    }

    @Test
    void leavesAlonePdfsThatAlreadyHaveTextAndRespectsOnly() throws IOException {
        Path docs = documents();
        Files.writeString(docs.resolve("stretch").resolve("Y1.txt"), "already text");
        Files.write(docs.resolve("stretch").resolve("Y1.pdf"), PDF_BYTES);
        Files.write(docs.resolve("stretch").resolve("Z2.pdf"), PDF_BYTES);
        Stub llm = new Stub(TEXT);

        List<String> written = new Transcriber(llm).transcribeMissing(docs, Set.of("Z2"));

        assertThat(written).containsExactly("Z2");
        assertThat(llm.requests).hasSize(1);
    }

    @Test
    void theFixtureRecordsWhichFileWasSeenButNotItsBytes() throws IOException {
        Path fixtures = dir.resolve("fixtures");
        LlmClient recording = new RecordingLlmClient(new Stub(TEXT), new FixtureStore(fixtures));
        new Transcriber(recording).transcribeMissing(documents(), Set.of());

        String file = Files.readString(fixtures.resolve("X9-transcription.json"));
        JsonNode fixture = JSON.readTree(file);
        assertThat(fixture.path("attachments").get(0).asText()).startsWith("X9.pdf (application/pdf, 16 bytes, sha256 ");
        assertThat(file).doesNotContain("JVBER").doesNotContain("pretend");
    }

    @Test
    void aFixtureRecordedBeforeAttachmentsExistedStillLoads() throws IOException {
        Path fixtures = Files.createDirectories(dir.resolve("fixtures"));
        Files.writeString(fixtures.resolve("D01.json"),
                "{\"exchangeId\":\"D01\",\"model\":\"m\",\"system\":\"s\",\"user\":\"u\",\"response\":\"r\"}");
        FixtureStore.Exchange old = new FixtureStore(fixtures).find("D01").orElseThrow();
        assertThat(old.response()).isEqualTo("r");
        assertThat(old.attachments()).isEmpty();
    }

    @Test
    void aTranscribedDocumentIsExtractedAndFlaggedAndAPdfWithoutOneIsStillUnsupported() throws IOException {
        Path docs = documents();
        Stub vision = new Stub(TEXT);
        Path noText = dir.resolve("documents");
        PipelineRunner before = new PipelineRunner(new Extractor(catalog, new Stub("{\"flags\":[],\"cases\":[]}")));
        before.run(noText, dir.resolve("out1"), Set.of());
        JsonNode unsupported = JSON.readTree(dir.resolve("out1/X9.json").toFile());
        assertThat(unsupported.path("flags").get(0).asText()).isEqualTo("unsupported_format");

        new Transcriber(vision).transcribeMissing(docs, Set.of());
        String answer = "{\"flags\":[],\"cases\":[{\"label\":\"Jo\",\"fields\":{\"patient_age_years\":"
                + "{\"status\":\"extracted\",\"value\":40,\"confidence\":\"high\",\"quotes\":[\"40 years\"]}}}]}";
        new PipelineRunner(new Extractor(catalog, new Stub(answer))).run(docs, dir.resolve("out2"), Set.of());

        JsonNode result = JSON.readTree(dir.resolve("out2/X9.json").toFile());
        assertThat(result.path("flags")).extracting(JsonNode::asText).contains("transcribed_from_image");
        assertThat(result.path("flags")).extracting(JsonNode::asText).doesNotContain("unsupported_format");
        JsonNode age = result.path("cases").path(0).path("fields").path("patient_age_years");
        JsonNode p = age.path("provenance").path(0);
        String transcription = Files.readString(dir.resolve("documents/stretch/transcribed/X9.txt"));
        assertThat(transcription.substring(p.path("start").asInt(), p.path("end").asInt())).isEqualTo("40 years");
    }

    @Test
    void aTextThatCameWithTheDocumentIsNeverReplacedByATranscription() throws IOException {
        Path docs = documents();
        Files.writeString(docs.resolve("stretch").resolve("X9.txt"), "the original text");
        Files.createDirectories(docs.resolve("stretch/transcribed"));
        Files.writeString(docs.resolve("stretch/transcribed/X9.txt"), "a transcription");

        List<PipelineRunner.Source> sources = PipelineRunner.sources(docs);

        assertThat(sources).hasSize(1);
        assertThat(sources.get(0).transcribed()).isFalse();
        assertThat(Files.readString(sources.get(0).text())).isEqualTo("the original text");
    }
}

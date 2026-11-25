package com.example.caseintake.pipeline;

import com.example.caseintake.catalog.Catalog;
import com.example.caseintake.catalog.CatalogLoader;
import com.example.caseintake.llm.FixtureStore;
import com.example.caseintake.llm.LlmClient;
import com.example.caseintake.llm.LlmRequest;
import com.example.caseintake.llm.LlmResponse;
import com.example.caseintake.llm.ReplayLlmClient;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class DuplicateDetectorTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Path ROOT = Path.of("..");
    private static Catalog catalog;

    @TempDir
    Path dir;

    @BeforeAll
    static void load() {
        catalog = CatalogLoader.load(ROOT.resolve("catalog").resolve("field_catalog.json"));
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
            return new LlmResponse(answer, "stub/model");
        }
    }

    private void doc(String id, int cases) throws IOException {
        StringBuilder cs = new StringBuilder();
        for (int i = 0; i < cases; i++) {
            cs.append(i > 0 ? "," : "").append("{\"case_index\":").append(i).append(",\"label\":\"P\",\"fields\":{")
                    .append("\"patient_sex\":{\"status\":\"extracted\",\"value\":\"female\",\"confidence\":\"high\"}}}");
        }
        Files.writeString(dir.resolve(id + ".json"),
                "{\"document_id\":\"" + id + "\",\"catalog_version\":\"1.0\",\"flags\":[],\"cases\":[" + cs + "]}");
    }

    private JsonNode written() throws IOException {
        return JSON.readTree(dir.resolve("duplicates.json").toFile());
    }

    @Test
    void keepsAValidGroupAndDropsInvalidOnes() throws IOException {
        doc("A1", 1);
        doc("A2", 1);
        doc("A3", 1);
        Stub llm = new Stub("{\"groups\":["
                + "{\"document_ids\":[\"A1\",\"A2\"],\"confidence\":\"high\",\"reason\":\"same patient\"},"
                + "{\"document_ids\":[\"A3\",\"GHOST\"],\"confidence\":\"high\"},"
                + "{\"document_ids\":[\"A1\"]},"
                + "{\"document_ids\":[\"A2\",\"A3\"],\"confidence\":\"certain\"}]}");

        new DuplicateDetector(catalog, llm).detect(dir);

        JsonNode groups = written().path("groups");
        assertThat(groups).hasSize(2);
        assertThat(groups.get(0).path("document_ids")).extracting(JsonNode::asText).containsExactly("A1", "A2");
        assertThat(groups.get(0).path("confidence").asText()).isEqualTo("high");
        assertThat(groups.get(1).has("confidence")).as("an invalid confidence is dropped, not kept").isFalse();
    }

    @Test
    void documentsWithNoCaseAreNotSentToTheModel() throws IOException {
        doc("A1", 1);
        doc("A2", 0);
        Stub llm = new Stub("{\"groups\":[]}");

        new DuplicateDetector(catalog, llm).detect(dir);

        assertThat(llm.requests).as("fewer than two documents have a case, so no call is needed").isEmpty();
        assertThat(written().path("groups")).isEmpty();
    }

    @Test
    void theRequestUsesCatalogLabelsAndFencesTheData() throws IOException {
        doc("A1", 1);
        doc("A2", 1);
        Stub llm = new Stub("{\"groups\":[]}");

        new DuplicateDetector(catalog, llm).detect(dir);

        LlmRequest request = llm.requests.get(0);
        assertThat(request.exchangeId()).isEqualTo("duplicates");
        assertThat(request.user()).contains("<documents>").contains("</documents>").contains("\"Sex\":\"female\"");
        assertThat(request.user()).doesNotContain("patient_sex");
    }

    @Test
    void theCommittedRecordingReproducesTheCommittedDuplicates() throws IOException {
        Path out = dir.resolve("out");
        Files.createDirectories(out);
        try (var files = Files.list(ROOT.resolve("out"))) {
            for (Path f : files.filter(p -> !p.getFileName().toString().equals("duplicates.json")).toList()) {
                Files.copy(f, out.resolve(f.getFileName()));
            }
        }
        new DuplicateDetector(catalog, new ReplayLlmClient(new FixtureStore(ROOT.resolve("fixtures")))).detect(out);

        JsonNode replayed = JSON.readTree(out.resolve("duplicates.json").toFile());
        JsonNode committed = JSON.readTree(ROOT.resolve("out").resolve("duplicates.json").toFile());
        assertThat(replayed).isEqualTo(committed);
        assertThat(replayed.path("groups")).hasSize(1);
    }

    @Test
    void stretchDocumentsAreProcessedAndTheTranscribedImageIsFlagged() throws IOException {
        Path out = dir.resolve("replayed");
        new PipelineRunner(new Extractor(catalog, new ReplayLlmClient(new FixtureStore(ROOT.resolve("fixtures")))))
                .run(ROOT.resolve("documents"), out, Set.of());

        JsonNode s03 = JSON.readTree(out.resolve("S03.json").toFile());
        assertThat(s03.path("flags")).extracting(JsonNode::asText).containsExactly("transcribed_from_image");
        assertThat(s03.path("cases")).as("S03 is read from its transcription").hasSize(1);
        for (String id : List.of("D01", "D04", "S01", "S02", "S03", "S04")) {
            assertThat(JSON.readTree(out.resolve(id + ".json").toFile()))
                    .as(id).isEqualTo(JSON.readTree(ROOT.resolve("out").resolve(id + ".json").toFile()));
        }
    }
}

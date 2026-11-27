package com.example.caseintake.pipeline;

import com.example.caseintake.catalog.Catalog;
import com.example.caseintake.catalog.CatalogLoader;
import com.example.caseintake.llm.FixtureStore;
import com.example.caseintake.llm.ReplayLlmClient;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Replays the committed recordings against an edited catalog. The pipeline must follow the new catalog with no
 * code change: a value that no longer passes, and a field the recordings never covered, come out unknown with a note.
 */
class CatalogChangeReplayTest {

    private static final Path ROOT = Path.of("..");
    private static final ObjectMapper JSON = new ObjectMapper();

    @TempDir
    Path dir;

    private JsonNode replayD01(Path catalogFile) {
        Catalog catalog = CatalogLoader.load(catalogFile);
        Path out = dir.resolve("out");
        new PipelineRunner(new Extractor(catalog, new ReplayLlmClient(new FixtureStore(ROOT.resolve("fixtures")))))
                .run(ROOT.resolve("documents"), out, Set.of("D01"));
        try {
            return JSON.readTree(out.resolve("D01.json").toFile());
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }

    private Path editedCatalog(java.util.function.Consumer<ObjectNode> edit) throws IOException {
        ObjectNode root = (ObjectNode) JSON.readTree(ROOT.resolve("catalog").resolve("field_catalog.json").toFile());
        edit.accept(root);
        Path file = dir.resolve("edited_catalog.json");
        Files.writeString(file, JSON.writeValueAsString(root));
        return file;
    }

    @Test
    void unchangedCatalogReproducesTheCommittedOutput() throws IOException {
        JsonNode replayed = replayD01(ROOT.resolve("catalog").resolve("field_catalog.json"));
        JsonNode committed = JSON.readTree(ROOT.resolve("out").resolve("D01.json").toFile());
        assertThat(replayed).isEqualTo(committed);
    }

    @Test
    void aNewCatalogFieldComesOutUnknownWithANote() throws IOException {
        Path catalog = editedCatalog(root -> {
            ObjectNode extra = ((ArrayNode) root.get("fields")).addObject();
            extra.put("id", "added_later").put("label", "Added later").put("section", "report").put("type", "string");
        });

        JsonNode fields = replayD01(catalog).path("cases").path(0).path("fields");

        assertThat(fields.path("added_later").path("status").asText()).isEqualTo("unknown");
        assertThat(fields.path("added_later").path("note").asText()).contains("No value was found");
        assertThat(fields.size()).isEqualTo(JSON.valueToTree(CatalogLoader.load(catalog).fields()).size());
    }

    @Test
    void aValueThatNoLongerPassesTheCatalogBecomesUnknownWithTheReason() throws IOException {
        Path catalog = editedCatalog(root -> root.get("fields").forEach(field -> {
            if (field.path("type").asText().equals("integer")) {
                ((ObjectNode) field.get("validation")).put("max", 18);
            }
        }));

        JsonNode age = replayD01(catalog).path("cases").path(0).path("fields").path("patient_age_years");

        assertThat(age.path("status").asText()).isEqualTo("unknown");
        assertThat(age.path("note").asText()).contains("above the maximum");
    }

    @Test
    void aRemovedOptionMakesTheRecordedCodeUnknown() throws IOException {
        Path catalog = editedCatalog(root -> root.get("fields").forEach(field -> {
            if (field.path("id").asText().equals("suspect_drug_route")) {
                ArrayNode options = (ArrayNode) field.get("options");
                for (int i = options.size() - 1; i >= 0; i--) {
                    if (options.get(i).path("code").asText().equals("oral")) {
                        options.remove(i);
                    }
                }
            }
        }));

        JsonNode route = replayD01(catalog).path("cases").path(0).path("fields").path("suspect_drug_route");

        assertThat(route.path("status").asText()).isEqualTo("unknown");
        assertThat(route.path("note").asText()).contains("not one of the catalog options");
    }
}

package com.example.caseintake.web;

import com.example.caseintake.llm.FixtureStore;
import com.example.caseintake.llm.LlmClient;
import com.example.caseintake.llm.LlmException;
import com.example.caseintake.llm.LlmRequest;
import com.example.caseintake.llm.LlmResponse;
import com.example.caseintake.llm.RecordingLlmClient;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "app.catalog=../catalog/field_catalog.json",
        "app.documents=../documents",
        "app.out=../out"})
@AutoConfigureMockMvc
class UploadControllerTest {

    private static final Path RUN = Path.of("target", "test-upload-" + System.nanoTime());
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String TRANSCRIPTION = "Scanned form\nPatient: 67-year-old man\n";

    @DynamicPropertySource
    static void folders(DynamicPropertyRegistry registry) {
        registry.add("app.uploads", () -> RUN.resolve("uploads").toString());
        registry.add("app.reviews", () -> RUN.resolve("reviews").toString());
    }

    /** A model that reads every PDF as TRANSCRIPTION, extracts the patient's age, and fails on text containing FAIL. */
    static final class StubModel implements LlmClient {
        @Override
        public LlmResponse complete(LlmRequest request) {
            if (request.exchangeId().endsWith("-transcription")) {
                return new LlmResponse(TRANSCRIPTION, "stub/vision");
            }
            if (request.user().contains("FAIL")) {
                throw new LlmException("Claude returned HTTP 529 after 6 attempt(s): Overloaded");
            }
            return new LlmResponse("{\"flags\":[],\"cases\":[{\"label\":\"Patient\",\"fields\":{\"patient_age_years\":"
                    + "{\"status\":\"extracted\",\"value\":67,\"confidence\":\"high\",\"quotes\":[\"67-year-old\"]}}}]}",
                    "stub/model");
        }
    }

    static volatile boolean keySet = true;

    @TestConfiguration
    static class StubModelConfig {
        @Bean
        @Primary
        LlmClientFactory stubFactory() {
            return new LlmClientFactory() {
                @Override
                public boolean available() {
                    return keySet;
                }

                @Override
                public String model() {
                    return "stub/model";
                }

                @Override
                public LlmClient create(FixtureStore fixtures) {
                    return new RecordingLlmClient(new StubModel(), fixtures);
                }
            };
        }
    }

    @Autowired
    private MockMvc mvc;

    @BeforeEach
    void keyIsSet() {
        keySet = true;
    }

    private static MockMultipartHttpServletRequestBuilder add() {
        return multipart("/api/documents");
    }

    private static MockMultipartFile file(String name, byte[] content) {
        return new MockMultipartFile("file", name, "application/octet-stream", content);
    }

    @Test
    void theScreenIsToldWhetherAddingIsPossible() throws Exception {
        mvc.perform(get("/api/settings"))
                .andExpect(jsonPath("$.addDocuments").value(true))
                .andExpect(jsonPath("$.model").value("stub/model"));
        keySet = false;
        mvc.perform(get("/api/settings")).andExpect(jsonPath("$.addDocuments").value(false));
    }

    @Test
    void pastedTextGetsTheNextIdIsExtractedAndIsListedAsAdded() throws Exception {
        String text = "Report.\nThe patient is a 67-year-old man with a rash.";
        String body = mvc.perform(add().param("text", text))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.caseCount").value(1))
                .andReturn().getResponse().getContentAsString();
        String id = JSON.readTree(body).path("id").asText();
        assertThat(id).matches("U\\d\\d");

        mvc.perform(get("/api/documents"))
                .andExpect(jsonPath("$[?(@.id=='" + id + "')].added").value(true))
                .andExpect(jsonPath("$[?(@.id=='D01')].added").value(false));

        String detail = mvc.perform(get("/api/documents/" + id)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode doc = JSON.readTree(detail);
        assertThat(doc.path("text").asText()).isEqualTo(text);
        JsonNode p = doc.path("extraction").path("cases").path(0).path("fields").path("patient_age_years").path("provenance").path(0);
        assertThat(text.substring(p.path("start").asInt(), p.path("end").asInt())).isEqualTo("67-year-old");
    }

    @Test
    void aTextFileKeepsItsChosenIdWithPlainLineEndings() throws Exception {
        byte[] content = "﻿First line\r\nThe patient is a 67-year-old man.\r\n".getBytes(StandardCharsets.UTF_8);
        mvc.perform(add().file(file("report.txt", content)).param("id", "N77"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("N77"));

        String text = JSON.readTree(mvc.perform(get("/api/documents/N77")).andReturn().getResponse().getContentAsString())
                .path("text").asText();
        assertThat(text).isEqualTo("First line\nThe patient is a 67-year-old man.\n");
    }

    @Test
    void aPdfIsReadIntoTextFirstThenExtractedAndFlagged() throws Exception {
        byte[] pdf = "%PDF-1.4 pretend scan".getBytes(StandardCharsets.US_ASCII);
        mvc.perform(add().file(file("scan.PDF", pdf)).param("id", "P05"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.flags[0]").value("transcribed_from_image"));

        mvc.perform(get("/api/documents/P05"))
                .andExpect(jsonPath("$.text").value(TRANSCRIPTION))
                .andExpect(jsonPath("$.extraction.flags[0]").value("transcribed_from_image"));
        mvc.perform(get("/api/documents/P05/original"))
                .andExpect(status().isOk())
                .andExpect(result -> assertThat(result.getResponse().getContentAsByteArray()).isEqualTo(pdf));
        assertThat(RUN.resolve("uploads/fixtures/P05-transcription.json")).exists();
        assertThat(RUN.resolve("uploads/fixtures/P05.json")).exists();
    }

    @Test
    void refusalsSayWhatIsWrong() throws Exception {
        mvc.perform(add().param("text", "a 67-year-old man").param("id", "D01"))
                .andExpect(status().isConflict())
                .andExpect(result -> assertThat(result.getResolvedException()).hasMessageContaining("already exists"));
        mvc.perform(add().param("text", "a 67-year-old man").param("id", "../escape"))
                .andExpect(status().isBadRequest())
                .andExpect(result -> assertThat(result.getResolvedException()).hasMessageContaining("letters, numbers"));
        mvc.perform(add().file(file("report.docx", new byte[] {1, 2})))
                .andExpect(status().isBadRequest())
                .andExpect(result -> assertThat(result.getResolvedException()).hasMessageContaining(".txt and .pdf"));
        mvc.perform(add())
                .andExpect(status().isBadRequest())
                .andExpect(result -> assertThat(result.getResolvedException()).hasMessageContaining("Choose a .txt or .pdf file"));
    }

    @Test
    void withoutAKeyNothingIsWrittenAndTheReasonIsGiven() throws Exception {
        keySet = false;
        mvc.perform(add().param("text", "a 67-year-old man").param("id", "K01"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(result -> assertThat(result.getResolvedException()).hasMessageContaining("connect the AI service"));
        assertThat(RUN.resolve("uploads/documents/K01.txt")).doesNotExist();
    }

    @Test
    void aModelFailureLeavesNoHalfAddedDocument() throws Exception {
        mvc.perform(add().param("text", "please FAIL on this one").param("id", "F01"))
                .andExpect(status().isBadGateway())
                .andExpect(result -> assertThat(result.getResolvedException()).hasMessageContaining("couldn't be processed"));
        assertThat(RUN.resolve("uploads/documents/F01.txt")).doesNotExist();
        mvc.perform(get("/api/documents/F01")).andExpect(status().isNotFound());
        // The same id can be used again once the problem is gone.
        mvc.perform(add().param("text", "a 67-year-old man").param("id", "F01")).andExpect(status().isOk());
    }

    @Test
    void addingNeverTouchesTheCommittedFolders() throws Exception {
        Set<String> before = listing();
        mvc.perform(add().param("text", "a 67-year-old man").param("id", "C01")).andExpect(status().isOk());
        assertThat(listing()).isEqualTo(before);
    }

    private static Set<String> listing() throws IOException {
        try (Stream<Path> files = Stream.of("out", "fixtures", "documents").flatMap(UploadControllerTest::walk)) {
            return files.map(Path::toString).collect(Collectors.toSet());
        }
    }

    private static Stream<Path> walk(String folder) {
        try {
            return Files.walk(Path.of("..", folder)).toList().stream();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}

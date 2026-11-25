package com.example.caseintake.web;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "app.catalog=../catalog/field_catalog.json",
        "app.documents=../documents",
        "app.out=../out"})
@AutoConfigureMockMvc
class ReviewControllerTest {

    /** A folder only this test run uses, so decisions from an earlier run never leak into the counts. */
    private static final Path REVIEWS = Path.of("target", "test-reviews-" + System.nanoTime());

    @DynamicPropertySource
    static void reviewsFolder(DynamicPropertyRegistry registry) {
        registry.add("app.reviews", REVIEWS::toString);
    }

    @Autowired
    private MockMvc mvc;

    private static MockHttpServletRequestBuilder review(String doc, int caseIndex, String field, String body) {
        return patch("/api/documents/" + doc + "/cases/" + caseIndex + "/fields/" + field)
                .contentType(MediaType.APPLICATION_JSON).content(body);
    }

    @Test
    void acceptRecordsADecisionAndProgressGrows() throws Exception {
        mvc.perform(review("D01", 0, "patient_sex", "{\"action\":\"accept\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.review.action").value("accept"))
                .andExpect(jsonPath("$.review.reviewed_at").exists())
                .andExpect(jsonPath("$.reviewedFields").value(1))
                .andExpect(jsonPath("$.totalFields").value(16));

        mvc.perform(review("D01", 0, "patient_age_years", "{\"action\":\"reject\"}"))
                .andExpect(jsonPath("$.reviewedFields").value(2));

        mvc.perform(get("/api/documents/D01"))
                .andExpect(jsonPath("$.reviews.cases['0'].patient_sex.action").value("accept"))
                .andExpect(jsonPath("$.reviews.cases['0'].patient_age_years.action").value("reject"));
        mvc.perform(get("/api/documents"))
                .andExpect(jsonPath("$[?(@.id=='D01')].reviewedFields").value(2))
                .andExpect(jsonPath("$[?(@.id=='D01')].totalFields").value(16));
    }

    @Test
    void aValidEditIsStoredWithItsValue() throws Exception {
        mvc.perform(review("D02", 0, "patient_age_years", "{\"action\":\"edit\",\"value\":68}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.review.action").value("edit"))
                .andExpect(jsonPath("$.review.value").value(68));
    }

    @Test
    void anEditThatBreaksTheCatalogIsRefusedWithTheReason() throws Exception {
        // MockMvc does not render Spring's /error body, so the reason is read from the exception the controller threw.
        mvc.perform(review("D03", 0, "patient_age_years", "{\"action\":\"edit\",\"value\":500}"))
                .andExpect(status().isBadRequest())
                .andExpect(result -> assertThat(result.getResolvedException()).hasMessageContaining("above the maximum"));
        mvc.perform(review("D03", 0, "patient_sex", "{\"action\":\"edit\",\"value\":\"unicorn\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(result -> assertThat(result.getResolvedException())
                        .hasMessageContaining("not one of the catalog options"));
        mvc.perform(review("D03", 0, "patient_sex", "{\"action\":\"edit\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void editingAnUnknownFieldToAValidValueIsAllowed() throws Exception {
        // D01 left one field unknown; a reviewer can fill it in.
        mvc.perform(review("D01", 0, "seriousness_criteria", "{\"action\":\"edit\",\"value\":[\"hospitalization\"]}"))
                .andExpect(status().isOk());
    }

    @Test
    void clearRemovesTheDecision() throws Exception {
        mvc.perform(review("D05", 0, "country", "{\"action\":\"accept\"}")).andExpect(status().isOk());
        mvc.perform(review("D05", 0, "country", "{\"action\":\"clear\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.review").doesNotExist())
                .andExpect(jsonPath("$.reviewedFields").value(0));
    }

    @Test
    void badRequestsAreRefused() throws Exception {
        mvc.perform(review("D01", 0, "patient_sex", "{\"action\":\"approve\"}")).andExpect(status().isBadRequest());
        mvc.perform(review("D01", 0, "patient_sex", "{}")).andExpect(status().isBadRequest());
        mvc.perform(review("D01", 0, "not_a_field", "{\"action\":\"accept\"}")).andExpect(status().isNotFound());
        mvc.perform(review("D01", 5, "patient_sex", "{\"action\":\"accept\"}")).andExpect(status().isNotFound());
        mvc.perform(review("NOPE", 0, "patient_sex", "{\"action\":\"accept\"}")).andExpect(status().isNotFound());
        mvc.perform(review("D06", 0, "patient_sex", "{\"action\":\"accept\"}")).andExpect(status().isNotFound());
    }

    @Test
    void reviewingNeverChangesThePipelineOutput() throws Exception {
        Path out = Path.of("..", "out", "D01.json");
        String before = Files.readString(out);
        mvc.perform(review("D01", 0, "country", "{\"action\":\"edit\",\"value\":\"FR\"}")).andExpect(status().isOk());
        assertThat(Files.readString(out)).isEqualTo(before);
    }
}

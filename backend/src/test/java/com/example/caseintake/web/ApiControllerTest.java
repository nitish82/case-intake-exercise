package com.example.caseintake.web;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "app.catalog=../catalog/field_catalog.json",
        "app.documents=../documents",
        "app.out=../out",
        "app.reviews=target/test-reviews-api"})
@AutoConfigureMockMvc
class ApiControllerTest {

    @Autowired
    private MockMvc mvc;

    @Test
    void catalogIsServed() throws Exception {
        mvc.perform(get("/api/catalog"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fields").isArray())
                .andExpect(jsonPath("$.sections").isArray());
    }

    @Test
    void documentListHasIdTitleCaseCountAndFlags() throws Exception {
        mvc.perform(get("/api/documents"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(12)))
                .andExpect(jsonPath("$[0].id").value("D01"))
                .andExpect(jsonPath("$[0].title").value("Suspected adverse drug reaction"))
                .andExpect(jsonPath("$[0].caseCount").value(1))
                .andExpect(jsonPath("$[0].flags").isArray());
    }

    @Test
    void documentWithNoCaseIsListedWithZeroCases() throws Exception {
        mvc.perform(get("/api/documents"))
                .andExpect(jsonPath("$[?(@.id=='D06')].caseCount").value(0));
    }

    @Test
    void documentDetailHasTextAndExtraction() throws Exception {
        mvc.perform(get("/api/documents/D01"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("D01"))
                .andExpect(jsonPath("$.text").value(org.hamcrest.Matchers.containsString("Mrs M.K.")))
                .andExpect(jsonPath("$.extraction.document_id").value("D01"))
                .andExpect(jsonPath("$.extraction.cases[0].fields").exists());
    }

    @Test
    void stretchDocumentsAreListedAndAnImageOnlyPdfIsFlaggedWithNoText() throws Exception {
        mvc.perform(get("/api/documents"))
                .andExpect(jsonPath("$[?(@.id=='S01')].caseCount").value(1))
                .andExpect(jsonPath("$[?(@.id=='S03')].caseCount").value(0))
                .andExpect(jsonPath("$[?(@.id=='S03')].flags[0]").value("unsupported_format"));
        mvc.perform(get("/api/documents/S03"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.text").value(""));
        mvc.perform(get("/api/documents/S01"))
                .andExpect(jsonPath("$.text").value(org.hamcrest.Matchers.containsString("digoxin")));
    }

    @Test
    void duplicatesAreServed() throws Exception {
        mvc.perform(get("/api/duplicates"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groups[0].document_ids[0]").value("S01"))
                .andExpect(jsonPath("$.groups[0].document_ids[1]").value("S02"));
    }

    @Test
    void duplicatesFileIsNotListedAsADocument() throws Exception {
        mvc.perform(get("/api/documents")).andExpect(jsonPath("$[?(@.id=='duplicates')]").isEmpty());
    }

    @Test
    void unknownDocumentIs404() throws Exception {
        mvc.perform(get("/api/documents/NOPE")).andExpect(status().isNotFound());
    }

    @Test
    void pathTraversalIsRejected() throws Exception {
        mvc.perform(get("/api/documents/..%2Fcatalog%2Ffield_catalog")).andExpect(status().is4xxClientError());
    }
}

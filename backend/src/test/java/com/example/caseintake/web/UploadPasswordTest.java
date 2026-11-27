package com.example.caseintake.web;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** A hosted copy sets a password, so a stranger with the link cannot spend model credits by adding documents. */
@SpringBootTest(properties = {
        "app.catalog=../catalog/field_catalog.json",
        "app.documents=../documents",
        "app.out=../out",
        "app.upload-password=correct horse"})
@AutoConfigureMockMvc
@Import(UploadControllerTest.StubModelConfig.class)
class UploadPasswordTest {

    private static final Path RUN = Path.of("target", "test-upload-password-" + System.nanoTime());

    @DynamicPropertySource
    static void folders(DynamicPropertyRegistry registry) {
        registry.add("app.uploads", () -> RUN.resolve("uploads").toString());
        registry.add("app.reviews", () -> RUN.resolve("reviews").toString());
    }

    @Autowired
    private MockMvc mvc;

    @Test
    void theScreenIsToldToAskForThePassword() throws Exception {
        mvc.perform(get("/api/settings")).andExpect(jsonPath("$.passwordRequired").value(true));
    }

    @Test
    void addingWithoutOrWithAWrongPasswordIsRefusedAndWritesNothing() throws Exception {
        mvc.perform(multipart("/api/documents").param("text", "a 67-year-old man").param("id", "W01"))
                .andExpect(status().isUnauthorized())
                .andExpect(result -> assertThat(result.getResolvedException()).hasMessageContaining("password"));
        mvc.perform(multipart("/api/documents").param("text", "a 67-year-old man").param("id", "W01")
                        .header(UploadController.PASSWORD_HEADER, "correct hors"))
                .andExpect(status().isUnauthorized());
        assertThat(RUN.resolve("uploads/documents/W01.txt")).doesNotExist();
    }

    @Test
    void theRightPasswordAdds() throws Exception {
        mvc.perform(multipart("/api/documents").param("text", "a 67-year-old man").param("id", "W02")
                        .header(UploadController.PASSWORD_HEADER, "correct horse"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("W02"));
    }

    @Test
    void readingNeedsNoPassword() throws Exception {
        mvc.perform(get("/api/documents")).andExpect(status().isOk());
        mvc.perform(get("/api/documents/D01")).andExpect(status().isOk());
    }
}

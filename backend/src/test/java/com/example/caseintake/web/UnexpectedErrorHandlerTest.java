package com.example.caseintake.web;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.io.UncheckedIOException;

import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class UnexpectedErrorHandlerTest {

    @RestController
    static class Failing {
        @GetMapping("/broken")
        String broken() {
            throw new UncheckedIOException("Cannot read C:/secret/path/D01.json", new IOException("disk"));
        }

        @GetMapping("/missing")
        String missing() {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No such document.");
        }
    }

    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new Failing())
            .setControllerAdvice(new UnexpectedErrorHandler())
            .build();

    @Test
    void anUnexpectedErrorShowsAPlainSentenceAndNoInternalDetail() throws Exception {
        mvc.perform(get("/broken"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.message").value(containsString("Something went wrong")))
                .andExpect(jsonPath("$.message").value(not(containsString("secret"))));
    }

    @Test
    void anErrorMeantForTheReaderKeepsItsStatus() throws Exception {
        mvc.perform(get("/missing")).andExpect(status().isNotFound());
    }
}

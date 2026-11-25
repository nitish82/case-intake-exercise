package com.example.caseintake.pipeline;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class QuoteLocatorTest {

    @Test
    void matchesRealDocumentAtTheOffsetsOfTheReferenceOutput() throws IOException {
        String text = Files.readString(Path.of("..", "documents", "D01.txt"), StandardCharsets.UTF_8);
        QuoteLocator locator = new QuoteLocator(text);

        QuoteLocator.Span span = locator.find("Mrs M.K.").orElseThrow();

        assertThat(span.start()).isEqualTo(276);
        assertThat(span.end()).isEqualTo(284);
    }

    @Test
    void ignoresCaseAndRunsOfWhitespace() {
        String text = "The rash\n   appeared  on\tMonday.";
        QuoteLocator.Span span = new QuoteLocator(text).find("RASH appeared on monday").orElseThrow();
        assertThat(text.substring(span.start(), span.end())).isEqualTo("rash\n   appeared  on\tMonday");
    }

    @Test
    void countsCodePointsNotUtf16Units() {
        String text = "😀 fever began";
        QuoteLocator.Span span = new QuoteLocator(text).find("fever").orElseThrow();
        assertThat(span.start()).isEqualTo(2);
        assertThat(span.end()).isEqualTo(7);
    }

    @Test
    void returnsEmptyWhenTheQuoteIsNotInTheText() {
        assertThat(new QuoteLocator("no such words here").find("angioedema")).isEmpty();
        assertThat(new QuoteLocator("text").find("   ")).isEmpty();
    }
}

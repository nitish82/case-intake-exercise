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

    @Test
    void approximateMatchFindsAQuoteThatSkippedWords() {
        String text = "She attended the emergency department and was admitted for observation. Amoxicillin was stopped.";
        QuoteLocator locator = new QuoteLocator(text);

        assertThat(locator.find("she was admitted for observation")).as("not an exact copy").isEmpty();
        QuoteLocator.Span span = locator.findApproximate("she was admitted for observation").orElseThrow();

        assertThat(locator.textOf(span))
                .isEqualTo("She attended the emergency department and was admitted for observation");
    }

    @Test
    void approximateMatchIgnoresPunctuationTheModelAddedAndLineBreaksTheTextHas() {
        String text = "Dr A. Mensah\nConsultant Hepatologist\n";
        QuoteLocator locator = new QuoteLocator(text);

        assertThat(locator.find("Dr A. Mensah, Consultant Hepatologist")).isEmpty();
        QuoteLocator.Span span = locator.findApproximate("Dr A. Mensah, Consultant Hepatologist").orElseThrow();

        assertThat(locator.textOf(span)).isEqualTo("Dr A. Mensah\nConsultant Hepatologist");
    }

    @Test
    void approximateMatchRefusesQuotesThatAreNotReallyInTheText() {
        QuoteLocator locator = new QuoteLocator("The patient took amoxicillin 500 mg three times daily for a chest infection.");

        assertThat(locator.findApproximate("the patient was admitted to intensive care for sepsis")).isEmpty();
        assertThat(locator.findApproximate("angioedema of the lips")).isEmpty();
    }

    @Test
    void approximateMatchNeedsMostOfTheWordsInOrder() {
        QuoteLocator locator = new QuoteLocator("alpha bravo charlie delta echo foxtrot golf");
        // First and last words match but too little of what lies between them does.
        assertThat(locator.findApproximate("alpha zulu yankee xray whiskey golf")).isEmpty();
        assertThat(locator.findApproximate("alpha bravo delta echo golf")).isPresent();
    }

    @Test
    void shortQuotesMustMatchExactly() {
        QuoteLocator locator = new QuoteLocator("the rash was itchy and red and the rash spread");
        assertThat(locator.findApproximate("the rash")).isEmpty();
    }

    @Test
    void approximateOffsetsCountCodePoints() {
        String text = "😀 she attended and was admitted for observation";
        QuoteLocator locator = new QuoteLocator(text);
        QuoteLocator.Span span = locator.findApproximate("she was admitted for observation").orElseThrow();
        assertThat(span.start()).isEqualTo(2);
        assertThat(locator.textOf(span)).isEqualTo("she attended and was admitted for observation");
    }
}

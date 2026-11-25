package com.example.caseintake.web;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DocumentTitleTest {

    @Test
    void usesTheSubjectLineWhenPresent() {
        assertThat(DocumentTitle.of("Header\nSubject: Rash after tablets\nbody")).isEqualTo("Rash after tablets");
        assertThat(DocumentTitle.of("Date: 1 May\nRe: Suspected reaction\n")).isEqualTo("Suspected reaction");
    }

    @Test
    void fallsBackToTheFirstNonEmptyLine() {
        assertThat(DocumentTitle.of("\n\n  DISCHARGE SUMMARY  \nmore")).isEqualTo("DISCHARGE SUMMARY");
    }

    @Test
    void emptyTextGivesEmptyTitle() {
        assertThat(DocumentTitle.of("")).isEmpty();
    }
}

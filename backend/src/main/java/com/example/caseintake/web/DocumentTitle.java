package com.example.caseintake.web;

import java.util.Locale;

/** Picks a display title for a document: its subject line if it has one, otherwise its first non-empty line. */
final class DocumentTitle {

    private static final int HEADER_LINES_TO_SCAN = 15;
    private static final String[] SUBJECT_PREFIXES = {"subject:", "re:"};

    private DocumentTitle() {
    }

    static String of(String text) {
        String[] lines = text.split("\\R", -1);
        for (int i = 0; i < Math.min(lines.length, HEADER_LINES_TO_SCAN); i++) {
            String line = lines[i].strip();
            String lower = line.toLowerCase(Locale.ROOT);
            for (String prefix : SUBJECT_PREFIXES) {
                if (lower.startsWith(prefix) && line.length() > prefix.length()) {
                    return line.substring(prefix.length()).strip();
                }
            }
        }
        for (String line : lines) {
            if (!line.isBlank()) {
                return line.strip();
            }
        }
        return "";
    }
}

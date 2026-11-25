package com.example.caseintake.pipeline;

import java.util.Optional;

/**
 * Finds a quote in the document and returns its position as the checker counts it: 0-based Unicode code point
 * offsets into the text, end exclusive. Case and runs of whitespace are ignored when matching. The model is never
 * trusted for positions; they are always computed here.
 */
public final class QuoteLocator {

    /** Position of a quote. start is inclusive, end exclusive, both in code points. */
    public record Span(int start, int end) {
    }

    private final String normalized;
    /** For each UTF-16 unit of the normalized text, the code point offset it came from in the original. */
    private final int[] originalOffset;

    public QuoteLocator(String documentText) {
        StringBuilder out = new StringBuilder(documentText.length());
        int[] map = new int[documentText.length() + 1];
        int cpIndex = 0;
        boolean pendingSpace = false;
        int spaceOffset = 0;
        for (int i = 0; i < documentText.length(); ) {
            int cp = documentText.codePointAt(i);
            if (Character.isWhitespace(cp)) {
                if (!pendingSpace) {
                    pendingSpace = true;
                    spaceOffset = cpIndex;
                }
            } else {
                if (pendingSpace) {
                    map[out.length()] = spaceOffset;
                    out.append(' ');
                    pendingSpace = false;
                }
                int lower = Character.toLowerCase(cp);
                int before = out.length();
                out.appendCodePoint(lower);
                for (int u = before; u < out.length(); u++) {
                    map[u] = cpIndex;
                }
            }
            cpIndex++;
            i += Character.charCount(cp);
        }
        this.normalized = out.toString();
        this.originalOffset = map;
    }

    public Optional<Span> find(String quote) {
        String needle = normalize(quote);
        if (needle.isEmpty()) {
            return Optional.empty();
        }
        int at = normalized.indexOf(needle);
        if (at < 0) {
            return Optional.empty();
        }
        int lastUnit = at + needle.length() - 1;
        return Optional.of(new Span(originalOffset[at], originalOffset[lastUnit] + 1));
    }

    private static String normalize(String text) {
        StringBuilder out = new StringBuilder(text.length());
        boolean pendingSpace = false;
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            if (Character.isWhitespace(cp)) {
                pendingSpace = out.length() > 0;
            } else {
                if (pendingSpace) {
                    out.append(' ');
                    pendingSpace = false;
                }
                out.appendCodePoint(Character.toLowerCase(cp));
            }
            i += Character.charCount(cp);
        }
        return out.toString();
    }
}

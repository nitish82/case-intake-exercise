package com.example.caseintake.pipeline;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Finds a quote in the document and returns its position as the checker counts it: 0-based Unicode code point
 * offsets into the text, end exclusive. Case and runs of whitespace are ignored when matching. The model is never
 * trusted for positions; they are always computed here.
 *
 * <p>When a quote is not an exact copy (a word skipped, a comma added where the text has a line break), a careful
 * second attempt looks for the same words in order inside one short stretch of the document. It never returns text
 * the document does not contain: the caller gets a span and replaces the model's quote with the document's own words.
 */
public final class QuoteLocator {

    /** Position of a quote. start is inclusive, end exclusive, both in code points. */
    public record Span(int start, int end) {
    }

    /** A word (letters and digits) with its code point range in the document. */
    private record Word(String text, int start, int end) {
    }

    /** Quotes shorter than this must match exactly: a few words match too many places by chance. */
    private static final int MIN_WORDS_FOR_APPROXIMATE = 3;
    /** Share of the quote's words that must appear, in order, in the stretch of text that is returned. */
    private static final double MIN_WORD_SHARE = 0.85;
    /** How many extra words the document may have between the quote's words, at least. */
    private static final int MIN_EXTRA_WORDS = 6;

    private final String normalized;
    /** For each UTF-16 unit of the normalized text, the code point offset it came from in the original. */
    private final int[] originalOffset;
    private final int[] points;
    private final List<Word> words;

    public QuoteLocator(String documentText) {
        this.points = documentText.codePoints().toArray();
        this.words = wordsOf(points);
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

    /** The document's own text for a span, exactly as written. */
    public String textOf(Span span) {
        return new String(points, span.start(), span.end() - span.start());
    }

    /**
     * Looks for the quote's words, in order, inside one short stretch of the document that starts and ends with the
     * quote's first and last word. Returns the best stretch only when at least 85% of the quote's words are in it.
     */
    public Optional<Span> findApproximate(String quote) {
        List<String> wanted = wordsOf(quote.codePoints().toArray()).stream().map(Word::text).toList();
        int n = wanted.size();
        if (n < MIN_WORDS_FOR_APPROXIMATE) {
            return Optional.empty();
        }
        int longest = n + Math.max(MIN_EXTRA_WORDS, n);
        Span best = null;
        double bestShare = 0;
        int bestLength = Integer.MAX_VALUE;
        for (int i = 0; i < words.size(); i++) {
            if (!words.get(i).text().equals(wanted.get(0))) {
                continue;
            }
            for (int end = i + 1; end <= Math.min(words.size(), i + longest); end++) {
                if (!words.get(end - 1).text().equals(wanted.get(n - 1))) {
                    continue;
                }
                double share = (double) commonWords(wanted, i, end) / n;
                boolean better = share > bestShare || (share == bestShare && end - i < bestLength);
                if (share >= MIN_WORD_SHARE && better) {
                    best = new Span(words.get(i).start(), words.get(end - 1).end());
                    bestShare = share;
                    bestLength = end - i;
                }
            }
        }
        return Optional.ofNullable(best);
    }

    /** Length of the longest run of the quote's words that appear in order in words[from, to). */
    private int commonWords(List<String> wanted, int from, int to) {
        int[] previous = new int[to - from + 1];
        for (String word : wanted) {
            int[] current = new int[to - from + 1];
            for (int j = 1; j <= to - from; j++) {
                current[j] = word.equals(words.get(from + j - 1).text())
                        ? previous[j - 1] + 1
                        : Math.max(previous[j], current[j - 1]);
            }
            previous = current;
        }
        return previous[to - from];
    }

    private static List<Word> wordsOf(int[] codePoints) {
        List<Word> out = new ArrayList<>();
        int i = 0;
        while (i < codePoints.length) {
            if (!Character.isLetterOrDigit(codePoints[i])) {
                i++;
                continue;
            }
            int start = i;
            StringBuilder text = new StringBuilder();
            while (i < codePoints.length && Character.isLetterOrDigit(codePoints[i])) {
                text.appendCodePoint(Character.toLowerCase(codePoints[i]));
                i++;
            }
            out.add(new Word(text.toString(), start, i));
        }
        return out;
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

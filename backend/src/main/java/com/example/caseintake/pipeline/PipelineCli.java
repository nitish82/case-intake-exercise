package com.example.caseintake.pipeline;

import com.example.caseintake.catalog.Catalog;
import com.example.caseintake.catalog.CatalogLoader;
import com.example.caseintake.llm.FixtureStore;
import com.example.caseintake.llm.ClaudeClient;
import com.example.caseintake.llm.GeminiClient;
import com.example.caseintake.llm.LlmClient;
import com.example.caseintake.llm.PacingLlmClient;
import com.example.caseintake.llm.RecordingLlmClient;
import com.example.caseintake.llm.ReplayLlmClient;

import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * Command line for the pipeline.
 *
 * <pre>
 * pipeline run    [options]   call the model, record every exchange to fixtures, write out/ and out/duplicates.json
 * pipeline replay [options]   rebuild out/ from fixtures only; no key, no network
 * pipeline duplicates [opts]  call the model for the duplicate check only, over the existing out/
 * pipeline transcribe [opts]  read image-only PDFs with a vision model into documents/.../transcribed/<ID>.txt
 *
 * options: --catalog FILE  --documents DIR  --out DIR  --fixtures DIR  --only D01,D02
 *          --provider claude|gemini  --model NAME  --min-interval-ms N
 * </pre>
 * The API key is read from the environment (ANTHROPIC_API_KEY for claude, GEMINI_API_KEY for gemini), never from an
 * option or a file. The provider defaults to claude.
 */
public final class PipelineCli {

    private static final String RUN = "run";
    private static final String REPLAY = "replay";
    private static final String DUPLICATES = "duplicates";
    private static final String TRANSCRIBE = "transcribe";
    private static final String PROVIDER_CLAUDE = "claude";
    private static final String PROVIDER_GEMINI = "gemini";
    private static final String DEFAULT_PROVIDER = PROVIDER_CLAUDE;
    private static final String DEFAULT_CLAUDE_MODEL = "claude-sonnet-5-5";
    private static final String DEFAULT_GEMINI_MODEL = "gemini-2.5-flash";
    private static final String CLAUDE_KEY_VARIABLE = "ANTHROPIC_API_KEY";
    private static final String GEMINI_KEY_VARIABLE = "GEMINI_API_KEY";
    private static final int MAX_ATTEMPTS = 6;
    private static final Duration RETRY_BASE_DELAY = Duration.ofSeconds(5);
    /** Gap between calls. A free Gemini tier needs a wide one; a paid Claude key rarely does. */
    private static final long DEFAULT_CLAUDE_INTERVAL_MS = 1_000;
    private static final long DEFAULT_GEMINI_INTERVAL_MS = 6_000;

    private PipelineCli() {
    }

    /** @return the process exit code */
    public static int execute(String[] args) {
        if (args.length == 0 || !(RUN.equals(args[0]) || REPLAY.equals(args[0]) || DUPLICATES.equals(args[0])
                || TRANSCRIBE.equals(args[0]))) {
            System.err.println("Usage: pipeline run|replay|duplicates|transcribe [--catalog F] [--documents D] [--out D] [--fixtures D] [--only IDS]"
                    + " [--provider claude|gemini] [--model NAME] [--min-interval-ms N]");
            return 2;
        }
        Map<String, String> options = parseOptions(Arrays.copyOfRange(args, 1, args.length));
        Catalog catalog = CatalogLoader.load(Path.of(options.getOrDefault("catalog", "catalog/field_catalog.json")));
        FixtureStore fixtures = new FixtureStore(Path.of(options.getOrDefault("fixtures", "fixtures")));
        LlmClient llm = REPLAY.equals(args[0]) ? new ReplayLlmClient(fixtures) : liveClient(options, fixtures);

        Set<String> only = new LinkedHashSet<>();
        if (options.containsKey("only")) {
            only.addAll(Arrays.asList(options.get("only").split(",")));
        }
        Path out = Path.of(options.getOrDefault("out", "out"));
        if (TRANSCRIBE.equals(args[0])) {
            Set<String> ids = options.containsKey("only")
                    ? new LinkedHashSet<>(Arrays.asList(options.get("only").split(",")))
                    : Set.of();
            List<String> written = new Transcriber(llm).transcribeMissing(
                    Path.of(options.getOrDefault("documents", "documents")), ids);
            System.out.println(written.isEmpty() ? "Nothing to transcribe." : "Transcribed: " + String.join(", ", written));
            return 0;
        }
        if (DUPLICATES.equals(args[0])) {
            new DuplicateDetector(catalog, llm).detect(out);
            return 0;
        }
        try {
            new PipelineRunner(new Extractor(catalog, llm)).run(
                    Path.of(options.getOrDefault("documents", "documents")), out, only);
            // Duplicates are judged across all documents, so a run limited with --only skips the check.
            if (only.isEmpty()) {
                new DuplicateDetector(catalog, llm).detect(out);
            }
        } catch (ExtractionException e) {
            System.err.println(e.getMessage());
            return 1;
        }
        return 0;
    }

    private static LlmClient liveClient(Map<String, String> options, FixtureStore fixtures) {
        String provider = options.getOrDefault("provider", DEFAULT_PROVIDER);
        LlmClient client;
        long defaultInterval;
        switch (provider) {
            case PROVIDER_CLAUDE -> {
                client = new ClaudeClient(new ClaudeClient.Settings(
                        ClaudeClient.Settings.DEFAULT_BASE_URL, options.getOrDefault("model", DEFAULT_CLAUDE_MODEL),
                        System.getenv(CLAUDE_KEY_VARIABLE), MAX_ATTEMPTS, RETRY_BASE_DELAY,
                        ClaudeClient.Settings.DEFAULT_MAX_TOKENS));
                defaultInterval = DEFAULT_CLAUDE_INTERVAL_MS;
            }
            case PROVIDER_GEMINI -> {
                client = new GeminiClient(new GeminiClient.Settings(
                        GeminiClient.Settings.DEFAULT_BASE_URL, options.getOrDefault("model", DEFAULT_GEMINI_MODEL),
                        System.getenv(GEMINI_KEY_VARIABLE), MAX_ATTEMPTS, RETRY_BASE_DELAY));
                defaultInterval = DEFAULT_GEMINI_INTERVAL_MS;
            }
            default -> throw new IllegalArgumentException(
                    "Unknown provider '" + provider + "'. Supported: " + PROVIDER_CLAUDE + ", " + PROVIDER_GEMINI);
        }
        long interval = Long.parseLong(options.getOrDefault("min-interval-ms", String.valueOf(defaultInterval)));
        return new RecordingLlmClient(new PacingLlmClient(client, Duration.ofMillis(interval)), fixtures);
    }

    private static Map<String, String> parseOptions(String[] args) {
        Map<String, String> options = new HashMap<>();
        for (int i = 0; i < args.length; i += 2) {
            if (!args[i].startsWith("--") || i + 1 >= args.length) {
                throw new IllegalArgumentException("Bad option near '" + args[i] + "'");
            }
            options.put(args[i].substring(2), args[i + 1]);
        }
        return options;
    }
}

package com.example.caseintake.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ReviewStoreTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String DOC = "D99";

    @TempDir
    Path dir;

    private ReviewStore store;

    @BeforeEach
    void create() {
        store = new ReviewStore(new AppProperties(null, null, null, dir, null), JSON);
    }

    private static ObjectNode decision(String stamp) {
        ObjectNode node = JSON.createObjectNode();
        node.put("action", "accept");
        node.put("reviewed_at", stamp);
        return node;
    }

    @Test
    void manyReviewersChangingDifferentFieldsAtOnceNeverUndoEachOther() throws Exception {
        int reviewers = 40;
        ExecutorService pool = Executors.newFixedThreadPool(reviewers);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> done = new ArrayList<>();
        for (int i = 0; i < reviewers; i++) {
            int n = i;
            done.add(pool.submit(() -> {
                start.await();
                store.save(DOC, 0, "field_" + n, decision("t" + n), null);
                // Others read while writes are happening: they must always see a complete, valid file.
                store.load(DOC);
                return null;
            }));
        }
        start.countDown();
        for (Future<?> f : done) {
            f.get(30, TimeUnit.SECONDS);
        }
        pool.shutdown();

        JsonNode forCase = store.load(DOC).path("cases").path("0");
        assertThat(forCase.size()).as("every reviewer's decision is kept").isEqualTo(reviewers);
        JsonNode onDisk = JSON.readTree(dir.resolve(DOC + ".json").toFile());
        assertThat(onDisk.path("cases").path("0").size()).isEqualTo(reviewers);
    }

    @Test
    void noTemporaryFileIsLeftBehind() throws IOException {
        store.save(DOC, 0, "a", decision("t1"), null);
        store.save(DOC, 0, "b", decision("t2"), null);
        try (Stream<Path> files = Files.list(dir)) {
            assertThat(files.map(p -> p.getFileName().toString())).containsExactly(DOC + ".json");
        }
    }

    @Test
    void aSecondReviewerOnTheSameFieldIsRefusedInsteadOfOverwriting() {
        store.save(DOC, 0, "field", decision("first"), ReviewStore.NO_DECISION);

        assertThatThrownBy(() -> store.save(DOC, 0, "field", decision("second"), ReviewStore.NO_DECISION))
                .isInstanceOf(ReviewStore.ConflictException.class)
                .hasMessageContaining("changed by someone else")
                .satisfies(e -> assertThat(((ReviewStore.ConflictException) e).current().path("reviewed_at").asText())
                        .isEqualTo("first"));

        assertThat(store.load(DOC).path("cases").path("0").path("field").path("reviewed_at").asText())
                .as("the first decision is still there").isEqualTo("first");
    }

    @Test
    void aReviewerWhoSawTheCurrentDecisionMayChangeIt() {
        store.save(DOC, 0, "field", decision("first"), ReviewStore.NO_DECISION);
        store.save(DOC, 0, "field", decision("second"), "first");
        assertThat(store.load(DOC).path("cases").path("0").path("field").path("reviewed_at").asText())
                .isEqualTo("second");
    }

    @Test
    void clearingAlsoChecksWhatTheReviewerSaw() {
        store.save(DOC, 0, "field", decision("first"), null);
        assertThatThrownBy(() -> store.save(DOC, 0, "field", null, "something-older"))
                .isInstanceOf(ReviewStore.ConflictException.class);
        store.save(DOC, 0, "field", null, "first");
        assertThat(store.load(DOC).path("cases").path("0").has("field")).isFalse();
    }

    @Test
    void withoutBasedOnTheLastSaveWins() {
        store.save(DOC, 0, "field", decision("first"), null);
        store.save(DOC, 0, "field", decision("second"), null);
        assertThat(store.load(DOC).path("cases").path("0").path("field").path("reviewed_at").asText())
                .isEqualTo("second");
    }

    @Test
    void aDocumentNeverReviewedHasNoDecisions() {
        assertThat(store.load("D98").path("cases")).isEmpty();
    }
}

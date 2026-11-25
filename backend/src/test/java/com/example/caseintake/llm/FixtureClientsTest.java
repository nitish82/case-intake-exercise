package com.example.caseintake.llm;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FixtureClientsTest {

    @TempDir
    Path dir;

    private static LlmClient stub(String answer) {
        return new LlmClient() {
            @Override
            public String complete(LlmRequest request) {
                return answer;
            }

            @Override
            public String model() {
                return "stub/model";
            }
        };
    }

    @Test
    void recordedAnswerIsReplayedEvenWhenThePromptChanged() {
        FixtureStore store = new FixtureStore(dir);
        new RecordingLlmClient(stub("{\"cases\":[]}"), store)
                .complete(new LlmRequest("D01", "system v1", "document text"));

        LlmClient replay = new ReplayLlmClient(store, "stub/model");
        String answer = replay.complete(new LlmRequest("D01", "system v2, new field added", "document text"));

        assertThat(answer).isEqualTo("{\"cases\":[]}");
    }

    @Test
    void replayWithoutFixtureFailsLoudly() {
        LlmClient replay = new ReplayLlmClient(new FixtureStore(dir), "stub/model");
        assertThatThrownBy(() -> replay.complete(new LlmRequest("D99", "s", "u")))
                .isInstanceOf(MissingFixtureException.class)
                .hasMessageContaining("D99");
    }

    @Test
    void fixtureHoldsRequestAndResponseOnly() throws Exception {
        new RecordingLlmClient(stub("ok"), new FixtureStore(dir)).complete(new LlmRequest("D02", "sys", "usr"));
        String file = Files.readString(dir.resolve("D02.json"));
        assertThat(file).contains("\"system\"", "\"user\"", "\"response\"", "stub/model");
        assertThat(file.toLowerCase()).doesNotContain("api").doesNotContain("key").doesNotContain("authorization");
    }

    @Test
    void unsafeExchangeIdIsRejected() {
        FixtureStore store = new FixtureStore(dir);
        assertThatThrownBy(() -> store.find("../secret")).isInstanceOf(IllegalArgumentException.class);
    }
}

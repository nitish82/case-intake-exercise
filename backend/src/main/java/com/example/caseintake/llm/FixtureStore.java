package com.example.caseintake.llm;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/**
 * Reads and writes recorded model exchanges, one JSON file per exchange id. A fixture holds the request and
 * the response only. No header, URL or credential is ever part of it.
 */
public class FixtureStore {

    /**
     * A recorded exchange. attachments describes any files the model was shown (name, type, size, fingerprint); the
     * files themselves are not stored. Fixtures recorded before attachments existed have none.
     */
    public record Exchange(String exchangeId, String model, String system, String user, String response,
                           List<String> attachments) {

        public Exchange {
            attachments = attachments == null ? List.of() : List.copyOf(attachments);
        }
    }

    private static final ObjectMapper MAPPER = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);

    private final Path directory;

    public FixtureStore(Path directory) {
        this.directory = directory;
    }

    public void save(Exchange exchange) {
        try {
            Files.createDirectories(directory);
            Files.writeString(fileFor(exchange.exchangeId()), MAPPER.writeValueAsString(exchange) + "\n");
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot write fixture " + exchange.exchangeId(), e);
        }
    }

    public Optional<Exchange> find(String exchangeId) {
        Path file = fileFor(exchangeId);
        if (!Files.exists(file)) {
            return Optional.empty();
        }
        try {
            return Optional.of(MAPPER.readValue(file.toFile(), Exchange.class));
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read fixture " + file, e);
        }
    }

    private Path fileFor(String exchangeId) {
        if (!exchangeId.matches("[A-Za-z0-9_.-]+")) {
            throw new IllegalArgumentException("Unsafe exchange id: " + exchangeId);
        }
        return directory.resolve(exchangeId + ".json");
    }
}

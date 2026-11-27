package com.example.caseintake.web;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.nio.file.Path;

/**
 * Where the API finds its data. Paths are relative to the folder the server is started from (the repository root).
 * Review decisions are written to the reviews folder, and documents added from the screen to the uploads folder; neither
 * is ever written into out/, documents/ or fixtures/, which stay exactly what the pipeline produced and replay reproduces.
 */
@ConfigurationProperties(prefix = "app")
public record AppProperties(Path catalog, Path documents, Path out, Path reviews, Path uploads) {

    public AppProperties {
        catalog = catalog == null ? Path.of("catalog", "field_catalog.json") : catalog;
        documents = documents == null ? Path.of("documents") : documents;
        out = out == null ? Path.of("out") : out;
        reviews = reviews == null ? Path.of("reviews") : reviews;
        uploads = uploads == null ? Path.of("uploads") : uploads;
    }
}

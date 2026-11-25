package com.example.caseintake.web;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.nio.file.Path;

/** Where the API finds its data. Paths are relative to the folder the server is started from (the repository root). */
@ConfigurationProperties(prefix = "app")
public record AppProperties(Path catalog, Path documents, Path out) {

    public AppProperties {
        catalog = catalog == null ? Path.of("catalog", "field_catalog.json") : catalog;
        documents = documents == null ? Path.of("documents") : documents;
        out = out == null ? Path.of("out") : out;
    }
}

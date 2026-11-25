package com.example.caseintake.catalog;

import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

/** Reads the catalog file and checks it is internally consistent. A bad catalog fails loudly. */
public final class CatalogLoader {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private CatalogLoader() {
    }

    public static Catalog load(Path file) {
        try {
            Catalog catalog = MAPPER.readValue(file.toFile(), Catalog.class);
            verify(catalog);
            return catalog;
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read catalog " + file, e);
        }
    }

    static void verify(Catalog catalog) {
        Set<String> sectionIds = new HashSet<>();
        catalog.sections().forEach(s -> sectionIds.add(s.id()));
        Set<String> seen = new HashSet<>();
        for (Catalog.FieldDef f : catalog.fields()) {
            if (f.id() == null || f.id().isBlank()) {
                throw new IllegalStateException("Catalog field without an id");
            }
            if (!seen.add(f.id())) {
                throw new IllegalStateException("Duplicate field id in catalog: " + f.id());
            }
            if (f.type() == null) {
                throw new IllegalStateException("Catalog field " + f.id() + " has no type");
            }
            if (!sectionIds.contains(f.section())) {
                throw new IllegalStateException("Catalog field " + f.id() + " names unknown section " + f.section());
            }
            boolean coded = f.type() == FieldType.CODED || f.type() == FieldType.CODED_MULTI;
            if (coded && f.options().isEmpty()) {
                throw new IllegalStateException("Catalog field " + f.id() + " is coded but has no options");
            }
        }
    }
}

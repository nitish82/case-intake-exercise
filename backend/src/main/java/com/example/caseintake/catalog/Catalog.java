package com.example.caseintake.catalog;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The field catalog. It is the only place that defines field ids, types, options and validation rules.
 * Unknown top-level keys (such as the free-text description) are ignored on purpose.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record Catalog(
        @JsonProperty("catalog_version") String catalogVersion,
        Map<String, String> statuses,
        @JsonProperty("confidence_levels") List<String> confidenceLevels,
        List<Section> sections,
        List<FieldDef> fields) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Section(String id, String label) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Option(String code, String label) {
    }

    /** Validation keys the catalog may use. A null entry means the rule is absent. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Validation(String pattern, Double min, Double max) {
        public static final Validation NONE = new Validation(null, null, null);
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record FieldDef(
            String id,
            String label,
            String section,
            FieldType type,
            List<Option> options,
            Validation validation,
            String guidance) {

        public FieldDef {
            options = options == null ? List.of() : List.copyOf(options);
            validation = validation == null ? Validation.NONE : validation;
        }

        public boolean hasOption(String code) {
            return options.stream().anyMatch(o -> o.code().equals(code));
        }
    }

    public Catalog {
        statuses = statuses == null ? Map.of() : Map.copyOf(statuses);
        confidenceLevels = confidenceLevels == null ? List.of() : List.copyOf(confidenceLevels);
        sections = sections == null ? List.of() : List.copyOf(sections);
        fields = fields == null ? List.of() : List.copyOf(fields);
    }

    public Optional<FieldDef> field(String id) {
        return fields.stream().filter(f -> f.id().equals(id)).findFirst();
    }
}

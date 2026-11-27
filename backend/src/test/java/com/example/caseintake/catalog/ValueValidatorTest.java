package com.example.caseintake.catalog;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ValueValidatorTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static Catalog catalog;

    @BeforeAll
    static void loadCatalog() {
        catalog = CatalogLoader.load(Path.of("..", "catalog", "field_catalog.json"));
    }

    private static boolean valid(String fieldId, String json) throws Exception {
        Catalog.FieldDef field = catalog.field(fieldId).orElseThrow();
        JsonNode value = JSON.readTree(json);
        return ValueValidator.problem(field, value).isEmpty();
    }

    /** Picks the first field of a type, so tests do not depend on catalog field ids. */
    private static Catalog.FieldDef firstOfType(FieldType type) {
        return catalog.fields().stream().filter(f -> f.type() == type).findFirst().orElseThrow();
    }

    @Test
    void catalogLoadsWithEveryFieldTypeInUse() {
        assertThat(catalog.fields()).isNotEmpty();
        List<FieldType> types = catalog.fields().stream().map(Catalog.FieldDef::type).distinct().collect(Collectors.toList());
        assertThat(types).containsExactlyInAnyOrder(FieldType.values());
    }

    @Test
    void stringPatternIsEnforced() throws Exception {
        assertThat(valid("patient_initials", "\"AB\"")).isTrue();
        assertThat(valid("patient_initials", "\"a.b\"")).isFalse();
        assertThat(valid("country", "\"IN\"")).isTrue();
        assertThat(valid("country", "\"India\"")).isFalse();
    }

    @Test
    void integerRangeAndTypeAreEnforced() throws Exception {
        assertThat(valid("patient_age_years", "0")).isTrue();
        assertThat(valid("patient_age_years", "120")).isTrue();
        assertThat(valid("patient_age_years", "121")).isFalse();
        assertThat(valid("patient_age_years", "-1")).isFalse();
        assertThat(valid("patient_age_years", "45.5")).isFalse();
        assertThat(valid("patient_age_years", "\"45\"")).isFalse();
    }

    @Test
    void theReasonReadsWholeNumbersWithoutDecimals() throws Exception {
        Catalog.FieldDef age = catalog.field("patient_age_years").orElseThrow();
        assertThat(ValueValidator.problem(age, JSON.readTree("500"))).contains("500 is above the maximum 120");
        Catalog.FieldDef dose = catalog.field("suspect_drug_dose_value").orElseThrow();
        assertThat(ValueValidator.problem(dose, JSON.readTree("-0.5"))).contains("-0.5 is below the minimum 0");
    }

    @Test
    void numberMinimumIsEnforced() throws Exception {
        assertThat(valid("suspect_drug_dose_value", "0.25")).isTrue();
        assertThat(valid("suspect_drug_dose_value", "-1")).isFalse();
    }

    @Test
    void dateMustBeARealIsoDate() throws Exception {
        assertThat(valid("event_onset_date", "\"2026-04-03\"")).isTrue();
        assertThat(valid("event_onset_date", "\"03/04/2026\"")).isFalse();
        assertThat(valid("event_onset_date", "\"2026-02-30\"")).isFalse();
    }

    @Test
    void codedValueMustBeAnOptionCode() throws Exception {
        assertThat(valid("patient_sex", "\"female\"")).isTrue();
        assertThat(valid("patient_sex", "\"Female\"")).isFalse();
        assertThat(valid("patient_sex", "\"other\"")).isFalse();
    }

    @Test
    void codedMultiNeedsKnownDistinctCodes() throws Exception {
        assertThat(valid("seriousness_criteria", "[\"death\",\"hospitalization\"]")).isTrue();
        assertThat(valid("seriousness_criteria", "[\"death\",\"death\"]")).isFalse();
        assertThat(valid("seriousness_criteria", "[\"nonsense\"]")).isFalse();
        assertThat(valid("seriousness_criteria", "[]")).isFalse();
    }

    @Test
    void stringListMayBeEmptyButItemsMustBeText() throws Exception {
        assertThat(valid("concomitant_drugs", "[]")).isTrue();
        assertThat(valid("concomitant_drugs", "[\"aspirin\",\"metformin\"]")).isTrue();
        assertThat(valid("concomitant_drugs", "[\"\"]")).isFalse();
        assertThat(valid("concomitant_drugs", "\"aspirin\"")).isFalse();
    }

    @Test
    void nullAndMissingValuesAreRejected() {
        Catalog.FieldDef field = firstOfType(FieldType.STRING);
        assertThat(ValueValidator.problem(field, null)).isPresent();
        assertThat(ValueValidator.problem(field, JSON.nullNode())).isPresent();
    }

    @Test
    void unknownFieldTypeInCatalogFailsLoudly() {
        assertThatThrownBy(() -> FieldType.fromWireName("boolean"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("boolean");
    }
}

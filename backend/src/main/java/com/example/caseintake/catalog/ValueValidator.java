package com.example.caseintake.catalog;

import com.fasterxml.jackson.databind.JsonNode;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Checks one extracted value against its catalog definition. Types, options, pattern, min and max all come
 * from the catalog; nothing here names a field id. Returns the reason when the value is not acceptable.
 */
public final class ValueValidator {

    private static final Pattern ISO_DATE = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}$");

    private ValueValidator() {
    }

    /** @return empty when the value is valid, otherwise a short reason a reviewer can read. */
    public static Optional<String> problem(Catalog.FieldDef field, JsonNode value) {
        if (value == null || value.isNull() || value.isMissingNode()) {
            return Optional.of("no value");
        }
        return switch (field.type()) {
            case STRING -> text(field, value);
            case INTEGER -> integer(field, value);
            case NUMBER -> number(field, value);
            case DATE -> date(value);
            case CODED -> coded(field, value);
            case CODED_MULTI -> codedMulti(field, value);
            case STRING_LIST -> stringList(field, value);
        };
    }

    public static boolean isValid(Catalog.FieldDef field, JsonNode value) {
        return problem(field, value).isEmpty();
    }

    private static Optional<String> text(Catalog.FieldDef field, JsonNode value) {
        if (!value.isTextual() || value.asText().isBlank()) {
            return Optional.of("expected a non-empty string");
        }
        return pattern(field, value.asText());
    }

    private static Optional<String> pattern(Catalog.FieldDef field, String text) {
        String regex = field.validation().pattern();
        if (regex != null && !Pattern.compile(regex).matcher(text).find()) {
            return Optional.of("'" + text + "' does not match pattern " + regex);
        }
        return Optional.empty();
    }

    private static Optional<String> integer(Catalog.FieldDef field, JsonNode value) {
        if (!value.isIntegralNumber()) {
            return Optional.of("expected an integer");
        }
        return range(field, value.asDouble());
    }

    private static Optional<String> number(Catalog.FieldDef field, JsonNode value) {
        if (!value.isNumber()) {
            return Optional.of("expected a number");
        }
        return range(field, value.asDouble());
    }

    private static Optional<String> range(Catalog.FieldDef field, double number) {
        Double min = field.validation().min();
        Double max = field.validation().max();
        if (min != null && number < min) {
            return Optional.of(plain(number) + " is below the minimum " + plain(min));
        }
        if (max != null && number > max) {
            return Optional.of(plain(number) + " is above the maximum " + plain(max));
        }
        return Optional.empty();
    }

    /** 120.0 reads as 120; a real fraction keeps its decimals. */
    private static String plain(double number) {
        return number == Math.rint(number) ? String.valueOf((long) number) : String.valueOf(number);
    }

    private static Optional<String> date(JsonNode value) {
        if (!value.isTextual() || !ISO_DATE.matcher(value.asText()).matches()) {
            return Optional.of("expected an ISO date YYYY-MM-DD");
        }
        try {
            LocalDate.parse(value.asText());
            return Optional.empty();
        } catch (DateTimeException e) {
            return Optional.of("'" + value.asText() + "' is not a real calendar date");
        }
    }

    private static Optional<String> coded(Catalog.FieldDef field, JsonNode value) {
        if (!value.isTextual() || !field.hasOption(value.asText())) {
            return Optional.of("'" + value.asText() + "' is not one of the catalog options");
        }
        return Optional.empty();
    }

    private static Optional<String> codedMulti(Catalog.FieldDef field, JsonNode value) {
        if (!value.isArray() || value.isEmpty()) {
            return Optional.of("expected a non-empty list of option codes");
        }
        Set<String> seen = new HashSet<>();
        for (JsonNode item : value) {
            Optional<String> problem = coded(field, item);
            if (problem.isPresent()) {
                return problem;
            }
            if (!seen.add(item.asText())) {
                return Optional.of("duplicate option '" + item.asText() + "'");
            }
        }
        return Optional.empty();
    }

    private static Optional<String> stringList(Catalog.FieldDef field, JsonNode value) {
        if (!value.isArray()) {
            return Optional.of("expected a list of strings");
        }
        for (JsonNode item : value) {
            Optional<String> problem = text(field, item);
            if (problem.isPresent()) {
                return problem;
            }
        }
        return Optional.empty();
    }
}

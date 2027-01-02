package com.setupsworks.marunthagam.common.persistence;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import jakarta.persistence.Parameter;

import org.hibernate.query.Query;

/**
 * The bound values of a {@link NativeSql} statement. Each value goes in with its type, because PostgreSQL has to know
 * it when the value is null.
 */
public final class SqlValues {

    private final Map<String, Consumer<Query<?>>> values = new LinkedHashMap<>();

    private SqlValues() {
    }

    public static SqlValues none() {
        return new SqlValues();
    }

    public static SqlValues of(String name, UUID value) {
        return new SqlValues().and(name, value);
    }

    public static SqlValues of(String name, String value) {
        return new SqlValues().and(name, value);
    }

    public SqlValues and(String name, UUID value) {
        return typed(name, value, UUID.class);
    }

    public SqlValues and(String name, String value) {
        return typed(name, value, String.class);
    }

    public SqlValues and(String name, BigDecimal value) {
        return typed(name, value, BigDecimal.class);
    }

    public SqlValues and(String name, LocalDate value) {
        return typed(name, value, LocalDate.class);
    }

    public SqlValues and(String name, Instant value) {
        return typed(name, value, Instant.class);
    }

    public SqlValues and(String name, boolean value) {
        return typed(name, value, Boolean.class);
    }

    public SqlValues and(String name, int value) {
        return typed(name, value, Integer.class);
    }

    public SqlValues and(String name, long value) {
        return typed(name, value, Long.class);
    }

    /** For {@code in (:name)}; give at least one value, {@code in ()} is not SQL. */
    public SqlValues and(String name, Collection<?> several) {
        values.put(name, query -> query.setParameterList(name, several));
        return this;
    }

    private <T> SqlValues typed(String name, T value, Class<T> type) {
        values.put(name, query -> query.setParameter(name, value, type));
        return this;
    }

    /** A value the statement does not name is left out: an optional filter may have dropped its part of the text. */
    void bindTo(Query<?> query) {
        Set<String> named = query.getParameters().stream().map(Parameter::getName).collect(Collectors.toSet());
        values.forEach((name, value) -> {
            if (named.contains(name)) {
                value.accept(query);
            }
        });
    }
}

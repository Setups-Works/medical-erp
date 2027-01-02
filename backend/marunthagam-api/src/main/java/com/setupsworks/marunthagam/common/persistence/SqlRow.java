package com.setupsworks.marunthagam.common.persistence;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

import jakarta.persistence.Tuple;

/** One row of a {@link NativeSql} statement, read by column name or by position (from 0). An empty column is null. */
public final class SqlRow {

    private final Tuple row;

    SqlRow(Tuple row) {
        this.row = row;
    }

    public UUID uuid(String column) {
        return (UUID) row.get(column);
    }

    public UUID uuid(int column) {
        return (UUID) row.get(column);
    }

    public String text(String column) {
        return text(row.get(column));
    }

    public String text(int column) {
        return text(row.get(column));
    }

    public BigDecimal decimal(String column) {
        return decimal(row.get(column));
    }

    public BigDecimal decimal(int column) {
        return decimal(row.get(column));
    }

    /** A whole number that is always there, such as a count or a version. */
    public long count(String column) {
        return ((Number) row.get(column)).longValue();
    }

    public long count(int column) {
        return ((Number) row.get(column)).longValue();
    }

    public int number(String column) {
        return ((Number) row.get(column)).intValue();
    }

    public int number(int column) {
        return ((Number) row.get(column)).intValue();
    }

    public boolean flag(String column) {
        return Boolean.TRUE.equals(row.get(column));
    }

    public boolean flag(int column) {
        return Boolean.TRUE.equals(row.get(column));
    }

    public LocalDate day(String column) {
        return day(row.get(column));
    }

    public LocalDate day(int column) {
        return day(row.get(column));
    }

    public Instant instant(String column) {
        return instant(row.get(column));
    }

    public Instant instant(int column) {
        return instant(row.get(column));
    }

    private static String text(Object value) {
        return value == null ? null : value.toString();
    }

    private static BigDecimal decimal(Object value) {
        return value == null || value instanceof BigDecimal ? (BigDecimal) value : new BigDecimal(value.toString());
    }

    private static LocalDate day(Object value) {
        return value instanceof Date date ? date.toLocalDate() : (LocalDate) value;
    }

    private static Instant instant(Object value) {
        return switch (value) {
            case null -> null;
            case Timestamp time -> time.toInstant();
            case OffsetDateTime time -> time.toInstant();
            default -> (Instant) value;
        };
    }
}

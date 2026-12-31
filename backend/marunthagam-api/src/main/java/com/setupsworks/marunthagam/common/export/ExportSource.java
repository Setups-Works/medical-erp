package com.setupsworks.marunthagam.common.export;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;

import org.springframework.http.HttpStatus;

/**
 * Something the Export centre (ADM-07) can export: a report or a master. A module that owns the data registers a bean of this interface and the centre lists it, checks its permission, classes its columns
 * (SEC-11) and runs it as a job. {@link #run} writes the CSV through the sink exactly as the module's own download does (same permission, same row cap, same audit entry), so the centre never reads another
 * module's tables.
 */
public interface ExportSource {

    /** The filters a source may take, in the order the screen shows them. */
    List<String> ALL_PARAMS = List.of("from", "to", "asOf", "branchId", "q");

    /** lower-case-with-dashes, 2 to 40 characters; kept in {@code export_job.source_code} and {@code export_field_class}. */
    String code();

    String label();

    /** The heading the source is listed under (Sales, Stock, Masters). */
    String group();

    /** True for a master (medicines, parties), false for a report. */
    boolean master();

    /** The permission the module's own download needs; the centre checks it too. */
    String permission();

    /** Which of {@link #ALL_PARAMS} this source takes. */
    List<String> params();

    /** Writes the CSV to the sink and returns the number of data rows. */
    long run(Params params, ReportExporter.Sink sink);

    /** The filters of one run, as text. Reading a bad value is a 400 naming the filter. */
    record Params(Map<String, String> values) {

        public Params {
            values = values == null ? Map.of() : Map.copyOf(values);
        }

        public String text(String key) {
            String v = values.get(key);
            return v == null || v.isBlank() ? null : v.trim();
        }

        public LocalDate date(String key) {
            String v = text(key);
            if (v == null) {
                return null;
            }
            try {
                return LocalDate.parse(v);
            } catch (DateTimeParseException e) {
                throw bad(key, "Enter a valid date.");
            }
        }

        public UUID uuid(String key) {
            String v = text(key);
            if (v == null) {
                return null;
            }
            try {
                return UUID.fromString(v);
            } catch (IllegalArgumentException e) {
                throw bad(key, "Choose a branch from the list.");
            }
        }

        private static MarunthagamException bad(String key, String message) {
            return new MarunthagamException(HttpStatus.BAD_REQUEST, "EXPORT_PARAM_INVALID", message).setProperty("field", key);
        }
    }

    /** A source made from a lambda, for modules whose export is one service call. */
    @FunctionalInterface
    interface Runner {
        long run(Params params, ReportExporter.Sink sink);
    }

    static ExportSource of(String code, String label, String group, boolean master, String permission, List<String> params, Runner runner) {
        return new ExportSource() {
            @Override public String code() { return code; }
            @Override public String label() { return label; }
            @Override public String group() { return group; }
            @Override public boolean master() { return master; }
            @Override public String permission() { return permission; }
            @Override public List<String> params() { return List.copyOf(params); }
            @Override public long run(Params p, ReportExporter.Sink sink) { return runner.run(p, sink); }
        };
    }
}

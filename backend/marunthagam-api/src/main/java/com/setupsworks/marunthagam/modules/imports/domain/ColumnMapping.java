package com.setupsworks.marunthagam.modules.imports.domain;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.imports.api.ImportColumn;
import com.setupsworks.marunthagam.modules.imports.api.ImportRow;

import org.springframework.http.HttpStatus;

/**
 * Matches the header of a file to a handler's columns. A header cell matches a column when, ignoring case, spaces and
 * punctuation, it equals the column's key or label ("Generic name", "generic_name" and "genericName" are the same).
 * Header cells that match nothing are ignored (the job gets a warning). A required column that is missing, or a
 * column given twice, is a 400 before any job exists.
 */
public final class ColumnMapping {

    private final List<ImportColumn> columns;
    private final Map<Integer, String> keyByIndex;
    private final List<String> ignored;

    private ColumnMapping(List<ImportColumn> columns, Map<Integer, String> keyByIndex, List<String> ignored) {
        this.columns = columns;
        this.keyByIndex = keyByIndex;
        this.ignored = ignored;
    }

    public static ColumnMapping of(List<ImportColumn> columns, List<String> header) {
        return of(columns, header, Map.of());
    }

    /**
     * {@code aliases}: extra header names of another program's export, by column key (PLT-26). A name that is a column's
     * own key or label always wins, and an alias of a column the handler does not have is ignored.
     */
    public static ColumnMapping of(List<ImportColumn> columns, List<String> header, Map<String, String> aliases) {
        Map<String, String> keyByName = new LinkedHashMap<>();
        for (ImportColumn c : columns) {
            keyByName.put(normalise(c.key()), c.key());
            keyByName.put(normalise(c.label()), c.key());
        }
        aliases.forEach((alias, key) -> {
            if (columns.stream().anyMatch(c -> c.key().equals(key))) {
                keyByName.putIfAbsent(normalise(alias), key);
            }
        });
        Map<Integer, String> keyByIndex = new LinkedHashMap<>();
        Map<String, String> firstHeaderOf = new LinkedHashMap<>();
        List<String> ignored = new ArrayList<>();
        List<String> duplicated = new ArrayList<>();
        for (int i = 0; i < header.size(); i++) {
            String cell = header.get(i);
            if (cell.isEmpty()) {
                continue;
            }
            String key = keyByName.get(normalise(cell));
            if (key == null) {
                ignored.add(cell);
            } else if (firstHeaderOf.putIfAbsent(key, cell) != null) {
                duplicated.add(cell);
            } else {
                keyByIndex.put(i, key);
            }
        }
        if (!duplicated.isEmpty()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "IMPORTS_COLUMN_DUPLICATED",
                    "These columns appear more than once: " + String.join(", ", duplicated) + ".")
                    .setProperty("columns", duplicated);
        }
        List<String> missing = columns.stream().filter(ImportColumn::required)
                .filter(c -> !keyByIndex.containsValue(c.key())).map(ImportColumn::label).toList();
        if (!missing.isEmpty()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "IMPORTS_COLUMNS_MISSING",
                    "The file has no " + String.join(", ", missing) + " column. Download the template to see the "
                            + "column names.").setProperty("columns", missing);
        }
        return new ColumnMapping(columns, keyByIndex, List.copyOf(ignored));
    }

    /** Header cells that matched no column. */
    public List<String> ignoredColumns() {
        return ignored;
    }

    /** The row with every column of the handler by key; absent columns and empty cells are "". */
    public ImportRow row(TabularReader.SheetRow raw) {
        Map<String, String> values = new LinkedHashMap<>();
        columns.forEach(c -> values.put(c.key(), ""));
        keyByIndex.forEach((index, key) -> values.put(key, index < raw.cells().size() ? raw.cells().get(index) : ""));
        return new ImportRow(raw.rowNumber(), values);
    }

    public static String normalise(String s) {
        return s.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", "");
    }
}

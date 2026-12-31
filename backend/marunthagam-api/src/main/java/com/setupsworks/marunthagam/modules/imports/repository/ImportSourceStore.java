package com.setupsworks.marunthagam.modules.imports.repository;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** {@code import_source} and {@code import_source_alias}: shared reference data, read-only for the application. */
@Repository
public class ImportSourceStore {

    public record Source(String code, String label, String confidence) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    ImportSourceStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Source> all() {
        return jdbc.query("select code, label, confidence from import_source order by sort_order, code",
                (rs, n) -> new Source(rs.getString("code"), rs.getString("label"), rs.getString("confidence")));
    }

    public boolean exists(String code) {
        Integer n = jdbc.queryForObject("select count(*) from import_source where code = :code",
                new MapSqlParameterSource("code", code), Integer.class);
        return n != null && n > 0;
    }

    /** The extra header names of one source for one import type, as alias → column key. */
    public Map<String, String> aliases(String code, String importType) {
        Map<String, String> out = new LinkedHashMap<>();
        jdbc.query("select alias, column_key from import_source_alias where source_code = :code and import_type = :type "
                + "order by alias", new MapSqlParameterSource("code", code).addValue("type", importType),
                rs -> {
                    out.put(rs.getString("alias"), rs.getString("column_key"));
                });
        return out;
    }
}

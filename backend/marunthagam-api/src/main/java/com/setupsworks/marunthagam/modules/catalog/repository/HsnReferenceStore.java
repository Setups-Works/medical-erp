package com.setupsworks.marunthagam.modules.catalog.repository;

import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Common pharmacy HSN codes (hsn_reference), the same for every tenant. */
@Repository
public class HsnReferenceStore {

    public record Row(String code, String description) {
    }

    private final JdbcTemplate jdbc;

    HsnReferenceStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Row> all() {
        return jdbc.query("select code, description from hsn_reference order by sort_order, code",
                (rs, n) -> new Row(rs.getString("code"), rs.getString("description")));
    }
}

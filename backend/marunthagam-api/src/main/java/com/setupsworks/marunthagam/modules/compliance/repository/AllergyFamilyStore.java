package com.setupsworks.marunthagam.modules.compliance.repository;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** {@code allergy_family}: the drug families allergies are recorded as. Platform data, the same for every business. */
@Repository
public class AllergyFamilyStore {

    private final NamedParameterJdbcTemplate jdbc;

    AllergyFamilyStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Map<String, Set<String>> saltsOfFamily() {
        Map<String, Set<String>> out = new HashMap<>();
        jdbc.query("select family, salt from allergy_family", rs -> {
            out.computeIfAbsent(rs.getString("family"), k -> new HashSet<>()).add(rs.getString("salt"));
        });
        return out;
    }
}

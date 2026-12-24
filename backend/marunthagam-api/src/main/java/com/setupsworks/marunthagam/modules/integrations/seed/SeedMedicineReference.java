package com.setupsworks.marunthagam.modules.integrations.seed;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;

import com.setupsworks.marunthagam.modules.integrations.api.MedicineReference;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

/**
 * The bundled medicine list behind {@link MedicineReference} (CAT-10). A search matches names that start with the typed
 * text first, then names and compositions that contain it. The list is only what the operator loaded; an empty list
 * answers "no matches", never an error. Only the typed text leaves the screen; nothing here sees tenant data.
 */
public class SeedMedicineReference implements MedicineReference {

    private static final RowMapper<Hit> HIT = (rs, n) -> new Hit(rs.getString("id"), rs.getString("name"),
            rs.getString("composition"), rs.getString("dosage_form"), rs.getString("manufacturer"),
            rs.getString("packaging"), rs.getBigDecimal("mrp"));

    private final NamedParameterJdbcTemplate jdbc;
    private final Clock clock;

    public SeedMedicineReference(NamedParameterJdbcTemplate jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Override
    public String source() {
        return "seed";
    }

    @Override
    public SearchResult search(String query, int limit) {
        String like = query.toLowerCase().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        MapSqlParameterSource p = new MapSqlParameterSource("prefix", like + "%").addValue("any", "%" + like + "%")
                .addValue("limit", limit);
        List<Hit> hits = jdbc.query("""
                select id, name, composition, dosage_form, manufacturer, packaging, mrp
                  from ref_medicine_seed
                 where lower(name) like :any escape '\\' or lower(composition) like :any escape '\\'
                 order by (lower(name) like :prefix escape '\\') desc, lower(name), id
                 limit :limit""", p, HIT);
        Long total = jdbc.queryForObject("""
                select count(*) from ref_medicine_seed
                 where lower(name) like :any escape '\\' or lower(composition) like :any escape '\\'""", p, Long.class);
        return new SearchResult(query, total == null ? hits.size() : total.intValue(), hits, Notes.NONE);
    }

    @Override
    public Product product(String productId) {
        return jdbc.query("""
                select id, name, composition, dosage_form, manufacturer, pack_type, pack_quantity, packaging, mrp
                  from ref_medicine_seed where id = :id""", new MapSqlParameterSource("id", productId),
                (rs, n) -> new Product(rs.getString("id"), rs.getString("name"), rs.getString("composition"),
                        rs.getString("dosage_form"), rs.getString("manufacturer"), rs.getString("pack_type"),
                        (BigDecimal) rs.getBigDecimal("pack_quantity"), rs.getString("packaging"),
                        rs.getBigDecimal("mrp"), null, List.of(), null, source(), clock.instant()))
                .stream().findFirst().orElseThrow(() -> new MedicineLookupException(Failure.NOT_FOUND, "Unknown product"));
    }
}

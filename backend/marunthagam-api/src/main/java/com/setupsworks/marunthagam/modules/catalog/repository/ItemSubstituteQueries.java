package com.setupsworks.marunthagam.modules.catalog.repository;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.catalog.service.ItemSubstituteService.Substitute;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * The substitute lookup (CAT-09): active medicines of the tenant whose {@code composition_key} (normalised salts and
 * strengths, see V202612061800) and dosage form equal the source medicine's. The source is joined in SQL so the key is
 * computed in one place only.
 */
@Repository
public class ItemSubstituteQueries {

    private final NamedParameterJdbcTemplate jdbc;

    ItemSubstituteQueries(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** True when the medicine's composition text has at least one salt once normalised. */
    public boolean hasKey(UUID tenantId, UUID id) {
        Boolean has = jdbc.queryForObject("select composition_key is not null from item where tenant_id = :t and id = :id",
                new MapSqlParameterSource("t", tenantId).addValue("id", id), Boolean.class);
        return Boolean.TRUE.equals(has);
    }

    /** Active substitutes by name, at most {@code limit}; a merged-away medicine is inactive, so never listed. */
    public List<Substitute> find(UUID tenantId, UUID id, int limit) {
        return jdbc.query("""
                select i.id, i.code, i.name, i.brand, m.name as manufacturer_name, i.pack_label, i.schedule, lo.label as schedule_label,
                       i.rx_required, i.discontinued_at is not null as discontinued,
                       i.schedule is distinct from src.schedule as schedule_differs
                  from item src
                  join item i on i.tenant_id = src.tenant_id and i.composition_key = src.composition_key
                             and lower(i.dosage_form) = lower(src.dosage_form) and i.id <> src.id and i.is_active
                  left join manufacturer m on m.id = i.manufacturer_id
                  left join lookup_option lo on lo.list_code = 'drug_schedule' and lo.code = i.schedule
                 where src.tenant_id = :t and src.id = :id
                 order by lower(i.name), i.id
                 limit :limit""",
                new MapSqlParameterSource("t", tenantId).addValue("id", id).addValue("limit", limit),
                (rs, n) -> new Substitute(rs.getObject("id", UUID.class), rs.getString("code"), rs.getString("name"),
                        rs.getString("brand"), rs.getString("manufacturer_name"), rs.getString("pack_label"),
                        rs.getString("schedule"), rs.getString("schedule_label"), (Boolean) rs.getObject("rx_required"),
                        rs.getBoolean("schedule_differs"), rs.getBoolean("discontinued")));
    }
}

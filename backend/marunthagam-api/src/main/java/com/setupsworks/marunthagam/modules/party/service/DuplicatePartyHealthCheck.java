package com.setupsworks.marunthagam.modules.party.service;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import com.setupsworks.marunthagam.modules.tenancy.api.DataHealthCheck;

/** Possible duplicate parties (ADM-14). Read only. */
@Component
class DuplicatePartyHealthCheck implements DataHealthCheck {

    private final NamedParameterJdbcTemplate jdbc;

    DuplicatePartyHealthCheck(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public String code() {
        return "DUPLICATE_PARTY";
    }

    @Override
    public String title() {
        return "Possible duplicate parties";
    }

    @Override
    public int order() {
        return 40;
    }

    @Override
    public Found run(UUID tenantId, int limit) {
        List<Finding> rows = new ArrayList<>();
        long[] total = { 0 };
        jdbc.query("""
                select d.kind, d.value, d.names, d.copies, count(*) over () as total
                  from (select 'GSTIN' as kind, gstin as value, string_agg(name, ', ' order by name) as names,
                               count(*) as copies
                          from party where tenant_id = :tenantId and is_active and gstin is not null
                         group by party_type, gstin having count(*) > 1
                        union all
                        select 'mobile number', phone, string_agg(name, ', ' order by name), count(*)
                          from party where tenant_id = :tenantId and is_active and phone is not null
                         group by party_type, phone having count(*) > 1
                        union all
                        select 'name', lower(btrim(name)), string_agg(name, ', ' order by name), count(*)
                          from party where tenant_id = :tenantId and is_active
                         group by party_type, lower(btrim(name)) having count(*) > 1) d
                 order by d.names, d.kind
                 limit :limit
""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("limit", limit), rs -> {
                    total[0] = rs.getLong("total");
                    rows.add(new Finding(rs.getString("names"), rs.getInt("copies") + " with the same " + rs.getString("kind"),
                            "/masters/parties/merge/"));
                });
        return new Found(total[0], rows);
    }
}

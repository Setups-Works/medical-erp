package com.setupsworks.marunthagam.modules.catalog.repository;

import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** The medicines' preferred-supplier lists that point at a supplier (Party merge, PTY-31). */
@Repository
public class CatalogPartyLinkStore {

    private final NamedParameterJdbcTemplate jdbc;

    CatalogPartyLinkStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public long countPreferred(UUID tenantId, UUID partyId) {
        Long n = jdbc.queryForObject("select count(*) from item_preferred_supplier where tenant_id = :tenantId "
                + "and party_id = :id", new MapSqlParameterSource("tenantId", tenantId).addValue("id", partyId),
                Long.class);
        return n == null ? 0 : n;
    }

    /** A medicine that already lists the survivor keeps its list as it is; the merged supplier's entry stays put. */
    public int repointPreferred(UUID tenantId, UUID keepId, UUID mergedId) {
        return jdbc.update("""
                update item_preferred_supplier s set party_id = :keepId
                 where s.tenant_id = :tenantId and s.party_id = :mergedId
                   and not exists (select 1 from item_preferred_supplier k where k.tenant_id = s.tenant_id
                        and k.item_id = s.item_id and k.party_id = :keepId)""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("keepId", keepId)
                        .addValue("mergedId", mergedId));
    }
}

package com.setupsworks.marunthagam.modules.trade.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import com.setupsworks.marunthagam.common.persistence.Uuids;

/** {@code trade_item_map}: which of the retailer's medicines a distributor's medicine is. */
@Repository
public class TradeItemMapStore {

    private final NamedParameterJdbcTemplate jdbc;

    TradeItemMapStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record Saved(UUID itemId, String by) {
    }

    /** By distributor item; a match to a medicine that was made inactive is left out, so it is asked again. */
    public Map<UUID, Saved> find(UUID tenantId, UUID connectionId, Collection<UUID> distributorItemIds) {
        Map<UUID, Saved> out = new HashMap<>();
        if (!distributorItemIds.isEmpty()) {
            jdbc.query("""
                    select m.distributor_item_id, m.item_id, m.matched_by from trade_item_map m
                      join item i on i.tenant_id = m.tenant_id and i.id = m.item_id and i.is_active
                     where m.tenant_id = :t and m.connection_id = :c and m.distributor_item_id in (:ids)""",
                    new MapSqlParameterSource("t", tenantId).addValue("c", connectionId).addValue("ids", distributorItemIds),
                    rs -> { out.put(rs.getObject(1, UUID.class), new Saved(rs.getObject(2, UUID.class), rs.getString(3))); });
        }
        return out;
    }

    /** The distributor's medicines already matched to these of ours. */
    public Set<UUID> matchedTo(UUID tenantId, UUID connectionId, Collection<UUID> itemIds) {
        return itemIds.isEmpty() ? Set.of() : new HashSet<>(jdbc.queryForList("""
                select distributor_item_id from trade_item_map
                 where tenant_id = :t and connection_id = :c and item_id in (:ids)""",
                new MapSqlParameterSource("t", tenantId).addValue("c", connectionId).addValue("ids", itemIds), UUID.class));
    }

    public void save(UUID tenantId, UUID connectionId, UUID distributorItemId, UUID itemId, String by, UUID userId, Instant now) {
        jdbc.update("""
                insert into trade_item_map (id, tenant_id, connection_id, distributor_item_id, item_id, matched_by,
                                            created_at, created_by, updated_at, updated_by)
                values (:id, :t, :c, :theirs, :ours, :how, :now, :by, :now, :by)
                on conflict (tenant_id, connection_id, distributor_item_id) do update
                   set item_id = excluded.item_id, matched_by = excluded.matched_by, updated_at = excluded.updated_at,
                       updated_by = excluded.updated_by, version = trade_item_map.version + 1""",
                new MapSqlParameterSource("id", Uuids.v7()).addValue("t", tenantId).addValue("c", connectionId)
                        .addValue("theirs", distributorItemId).addValue("ours", itemId).addValue("how", by)
                        .addValue("by", userId).addValue("now", Timestamp.from(now)));
    }

    public int repointItem(UUID tenantId, UUID keepId, UUID mergedId) {
        return jdbc.update("update trade_item_map set item_id = :keep, version = version + 1 where tenant_id = :t and item_id = :merged",
                new MapSqlParameterSource("t", tenantId).addValue("keep", keepId).addValue("merged", mergedId));
    }
}

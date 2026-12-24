package com.setupsworks.marunthagam.modules.sales.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class CustomerSalesSetupStore {

    private final NamedParameterJdbcTemplate jdbc;

    CustomerSalesSetupStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record Row(String rateLevel, UUID routeId, UUID salesmanId, long version, UUID agentId,
            java.math.BigDecimal salesmanPercent, java.math.BigDecimal agentPercent) {
    }

    public record Choice(UUID id, String name, boolean active) {
    }

    public record Level(String code, String label) {
    }

    public Optional<Row> find(UUID tenantId, UUID partyId) {
        return jdbc.query("select rate_level, route_id, salesman_id, version, agent_id, salesman_commission_percent, agent_commission_percent from customer_sales_setup "
                + "where tenant_id = :tenantId and party_id = :partyId",
                new MapSqlParameterSource("tenantId", tenantId).addValue("partyId", partyId),
                (rs, n) -> new Row(rs.getString("rate_level"), rs.getObject("route_id", UUID.class),
                        rs.getObject("salesman_id", UUID.class), rs.getLong("version"), rs.getObject("agent_id", UUID.class),
                        rs.getBigDecimal("salesman_commission_percent"), rs.getBigDecimal("agent_commission_percent"))).stream().findFirst();
    }

    public List<Level> levels() {
        return jdbc.query("select code, label from lookup_option where list_code = 'rate_level' and active "
                + "order by sort_order", (rs, n) -> new Level(rs.getString("code"), rs.getString("label")));
    }

    public List<Choice> routes(UUID tenantId) {
        return choices("select id, name, is_active from sales_route where tenant_id = :tenantId order by lower(name)",
                tenantId);
    }

    public List<Choice> salesmen(UUID tenantId) {
        return choices("select id, name, is_active from salesman where tenant_id = :tenantId order by lower(name)",
                tenantId);
    }

    public List<Choice> agents(UUID tenantId) {
        return choices("select id, name, is_active from agent where tenant_id = :tenantId order by lower(name)",
                tenantId);
    }

    private List<Choice> choices(String sql, UUID tenantId) {
        return jdbc.query(sql, new MapSqlParameterSource("tenantId", tenantId),
                (rs, n) -> new Choice(rs.getObject("id", UUID.class), rs.getString("name"), rs.getBoolean("is_active")));
    }

    /** Inserts when {@code version} is null, else updates that version; false when someone else got there first. */
    public boolean save(UUID tenantId, UUID partyId, Row next, Long version, UUID userId, Instant now) {
        var p = new MapSqlParameterSource("tenantId", tenantId).addValue("partyId", partyId)
                .addValue("level", next.rateLevel()).addValue("route", next.routeId())
                .addValue("salesman", next.salesmanId()).addValue("version", version)
                .addValue("agent", next.agentId()).addValue("salesmanPct", next.salesmanPercent())
                .addValue("agentPct", next.agentPercent())
                .addValue("by", userId).addValue("now", Timestamp.from(now));
        if (version == null) {
            return jdbc.update("""
                    insert into customer_sales_setup (tenant_id, party_id, rate_level, route_id, salesman_id,
                                                      agent_id, salesman_commission_percent, agent_commission_percent,
                                                      created_at, created_by, updated_at, updated_by)
                    values (:tenantId, :partyId, :level, :route, :salesman,
                            :agent, :salesmanPct, :agentPct, :now, :by, :now, :by)
                    on conflict do nothing""", p) == 1;
        }
        return jdbc.update("""
                update customer_sales_setup set rate_level = :level, route_id = :route, salesman_id = :salesman,
                       agent_id = :agent, salesman_commission_percent = :salesmanPct, agent_commission_percent = :agentPct,
                       updated_at = :now, updated_by = :by, version = version + 1
                 where tenant_id = :tenantId and party_id = :partyId and version = :version""", p) == 1;
    }
}

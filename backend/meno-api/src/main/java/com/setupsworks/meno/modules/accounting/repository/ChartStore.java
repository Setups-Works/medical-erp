package com.setupsworks.meno.modules.accounting.repository;

import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.meno.common.persistence.Uuids;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** A business's ledger groups and the ledgers under them (ACX-15). */
@Repository
public class ChartStore {

    public record Group(UUID id, String systemCode, String name, UUID parentId, String nature, boolean affectsGrossProfit) {
    }

    public record Ledger(UUID id, String code, String name, String kind, UUID groupId, String systemCode, boolean party) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    ChartStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Creates whatever of the default chart the business does not have yet; returns how many records it wrote. */
    public int createDefaults(UUID tenantId, UUID by, Instant now) {
        var p = new MapSqlParameterSource("tenantId", tenantId).addValue("by", by, Types.OTHER)
                .addValue("now", Timestamp.from(now));
        // One writer per business: two first reads must not both create the chart.
        jdbc.query("select pg_advisory_xact_lock(hashtext('chart:' || cast(:tenantId as text)))", p, rs -> { });
        int written = 0;
        for (var g : jdbc.queryForList("select system_code from system_ledger_group order by sort_order", p, String.class)) {
            written += jdbc.update("""
                    insert into ledger_group (id, tenant_id, system_code, name, parent_id, nature, affects_gross_profit,
                           sort_order, created_at, created_by, updated_at, updated_by)
                    select :id, :tenantId, s.system_code, s.name, parent.id, s.nature, s.affects_gross_profit,
                           s.sort_order, :now, :by, :now, :by
                      from system_ledger_group s
                      left join ledger_group parent on parent.tenant_id = :tenantId and parent.system_code = s.parent_code
                     where s.system_code = :c
                       and not exists (select 1 from ledger_group x where x.tenant_id = :tenantId and x.system_code = :c)""",
                    p.addValue("id", Uuids.v7()).addValue("c", g));
        }
        for (var c : jdbc.queryForList("select system_code from system_ledger where group_code is not null order by sort_order",
                p, String.class)) {
            p.addValue("c", c).addValue("id", Uuids.v7());
            written += ledger(p);
        }
        return written;
    }

    private int ledger(MapSqlParameterSource p) {
        String group = """
                (select g.id from ledger_group g join system_ledger s on s.group_code = g.system_code
                  where g.tenant_id = :tenantId and s.system_code = :c)""";
        // Already there (a posting made it, or an earlier run): only put it under its group.
        if (!jdbc.queryForList("select 1 from ledger_account where tenant_id = :tenantId and system_code = :c", p).isEmpty()) {
            return jdbc.update("update ledger_account set group_id = " + group + ", updated_at = :now, updated_by = :by"
                    + " where tenant_id = :tenantId and system_code = :c and group_id is null", p);
        }
        // A ledger the business already keeps under the same name and kind becomes the system one, so there is no twin.
        int adopted = jdbc.update("update ledger_account set system_code = :c, group_id = " + group
                + """
                , updated_at = :now, updated_by = :by
                 where id = (select a.id from ledger_account a join system_ledger s on s.system_code = :c
                              where a.tenant_id = :tenantId and a.system_code is null and a.party_id is null
                                and a.kind = s.kind and (lower(a.name) = lower(s.name) or lower(a.code) = lower(:c))
                              order by a.code limit 1)""", p);
        if (adopted > 0) {
            return adopted;
        }
        return jdbc.update("""
                insert into ledger_account (id, tenant_id, code, name, kind, system_code, group_id,
                       created_at, created_by, updated_at, updated_by)
                select :id, :tenantId,
                       case when exists (select 1 from ledger_account x where x.tenant_id = :tenantId
                                            and lower(x.code) = lower(s.system_code))
                            then left(s.system_code, 17) || '.S' else s.system_code end,
                       s.name, s.kind, s.system_code, g.id, :now, :by, :now, :by
                  from system_ledger s join ledger_group g on g.tenant_id = :tenantId and g.system_code = s.group_code
                 where s.system_code = :c""", p);
    }

    public List<Group> groups(UUID tenantId) {
        return jdbc.query("""
                select id, system_code, name, parent_id, nature, affects_gross_profit from ledger_group
                 where tenant_id = :tenantId order by sort_order, name""", new MapSqlParameterSource("tenantId", tenantId),
                (rs, n) -> new Group(rs.getObject("id", UUID.class), rs.getString("system_code"), rs.getString("name"),
                        rs.getObject("parent_id", UUID.class), rs.getString("nature"),
                        rs.getBoolean("affects_gross_profit")));
    }

    public List<Ledger> ledgers(UUID tenantId) {
        return jdbc.query("""
                select id, code, name, kind, group_id, system_code, party_id from ledger_account
                 where tenant_id = :tenantId order by name, code limit 1000""",
                new MapSqlParameterSource("tenantId", tenantId),
                (rs, n) -> new Ledger(rs.getObject("id", UUID.class), rs.getString("code"), rs.getString("name"),
                        rs.getString("kind"), rs.getObject("group_id", UUID.class), rs.getString("system_code"),
                        rs.getObject("party_id") != null));
    }

    public Optional<Ledger> ledger(UUID tenantId, UUID id) {
        return ledgers(tenantId).stream().filter(l -> l.id().equals(id)).findFirst();
    }

    public boolean otherNamed(String table, UUID tenantId, UUID id, String name) {
        String sql = "ledger_group".equals(table)
                ? "select exists (select 1 from ledger_group where tenant_id = :tenantId and id <> :id and lower(name) = lower(:n))"
                : "select exists (select 1 from ledger_account where tenant_id = :tenantId and id <> :id"
                        + " and lower(regexp_replace(btrim(name), '\\s+', ' ', 'g')) = lower(:n))";
        return Boolean.TRUE.equals(jdbc.queryForObject(sql,
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id).addValue("n", name), Boolean.class));
    }

    public void rename(String table, UUID tenantId, UUID id, String name, UUID by, Instant now) {
        String target = "ledger_group".equals(table) ? "ledger_group" : "ledger_account";
        jdbc.update("update " + target + " set name = :n, updated_at = :now, updated_by = :by, version = version + 1"
                + " where tenant_id = :tenantId and id = :id", new MapSqlParameterSource("tenantId", tenantId)
                        .addValue("id", id).addValue("n", name).addValue("by", by, Types.OTHER)
                        .addValue("now", Timestamp.from(now)));
    }
}

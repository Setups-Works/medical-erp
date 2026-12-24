package com.setupsworks.marunthagam.modules.identity.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class SandboxStore {

    /** Product masters and settings, parents before the rows that point at them. Constants: they go into SQL text. */
    private static final List<String> COPIED = List.of("unit", "storage_condition", "tax_rate", "manufacturer",
            "item_category", "brand", "item", "tenant_setting");

    public record Sandbox(String ownerEmail, Instant createdAt) {
    }

    private final JdbcTemplate jdbc;

    SandboxStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public boolean isSandbox(UUID tenantId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists (select 1 from tenant_sandbox where tenant_id = ?)", Boolean.class, tenantId));
    }

    public Optional<Sandbox> ofSource(UUID sourceTenantId) {
        return jdbc.query("select owner_email, created_at from tenant_sandbox where source_tenant_id = ? and kind = 'COPY'",
                (rs, i) -> new Sandbox(rs.getString(1), rs.getTimestamp(2).toInstant()), sourceTenantId)
                .stream().findFirst();
    }

    public String stateCodeOf(UUID tenantId) {
        return jdbc.queryForObject("select state_code from tenant where id = ?", String.class, tenantId);
    }

    public String nameOf(UUID tenantId) {
        return jdbc.queryForObject("select name from tenant where id = ?", String.class, tenantId);
    }

    public void insert(UUID tenantId, UUID sourceTenantId, String email, UUID by, Instant at) {
        jdbc.update("""
                insert into tenant_sandbox (tenant_id, source_tenant_id, owner_email, created_at, created_by)
                values (?, ?, ?, ?, ?)""", tenantId, sourceTenantId, email, Timestamp.from(at), by);
    }

    private record Column(String name, String type) {
    }

    private record Reference(String column, String table, boolean tenantOwned) {
    }

    /**
     * Copies every row of the listed tables to the new tenant. New ids are derived from the old id and the target, so
     * links between copied rows still meet; links to anything not copied are cleared. Needs a system scope.
     */
    public void copyMasters(UUID source, UUID target) {
        String salt = target.toString();
        for (String table : COPIED) {
            List<Column> columns = jdbc.query("""
                    select column_name, data_type from information_schema.columns
                    where table_schema = current_schema() and table_name = ? and is_generated = 'NEVER'
                    order by ordinal_position""", (rs, i) -> new Column(rs.getString(1), rs.getString(2)), table);
            List<Reference> references = jdbc.query("""
                    select a.attname, r.relname, exists (select 1 from pg_attribute t
                               where t.attrelid = r.oid and t.attname = 'tenant_id') as owned
                    from pg_constraint c
                    join lateral unnest(c.conkey) as k(attnum) on true
                    join pg_attribute a on a.attrelid = c.conrelid and a.attnum = k.attnum
                    join pg_class r on r.oid = c.confrelid
                    where c.contype = 'f' and c.conrelid = cast(? as regclass) and a.atttypid = 'uuid'::regtype
                      and a.attname <> 'tenant_id'""",
                    (rs, i) -> new Reference(rs.getString(1), rs.getString(2), rs.getBoolean(3)), table);
            List<String> names = new ArrayList<>();
            List<String> values = new ArrayList<>();
            List<Object> args = new ArrayList<>();
            for (Column c : columns) {
                names.add(c.name());
                Reference link = references.stream().filter(r -> r.column().equals(c.name())).findFirst().orElse(null);
                if (c.name().equals("tenant_id")) {
                    values.add("?");
                    args.add(target);
                } else if ((c.name().equals("id") && c.type().equals("uuid"))
                        || (link != null && COPIED.contains(link.table()))) {
                    values.add("cast(md5(cast(t." + c.name() + " as text) || ?) as uuid)");
                    args.add(salt);
                } else if (link != null && link.tenantOwned()) {
                    values.add("null");
                } else {
                    values.add("t." + c.name());
                }
            }
            args.add(source);
            jdbc.update("insert into " + table + " (" + String.join(", ", names) + ") select "
                    + String.join(", ", values) + " from " + table + " t where t.tenant_id = ? on conflict do nothing",
                    args.toArray());
        }
    }
}

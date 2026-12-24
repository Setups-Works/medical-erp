package com.setupsworks.marunthagam.modules.tenancy.repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** {@code custom_field_def}, {@code custom_field_value} and the target catalogue over plain JDBC (PLT-30). Record checks read the table the catalogue names (constrained to lower-case letters and underscores). */
@Repository
public class CustomFieldStore {

    public record Target(String code, String label, String table, String lockExpr) {
    }

    public record Def(UUID id, String target, String key, String label, String type, String options, boolean required, boolean searchable, boolean printable, boolean active, int sortOrder, long version) {
    }

    public record Value(UUID fieldId, String text, BigDecimal number, java.time.LocalDate date) {
    }

    public record Hit(UUID recordId, UUID fieldId, String text, BigDecimal number, java.time.LocalDate date) {
    }

    private static final String DEF_COLUMNS = "id, target, key, label, type, options::text as options, required, searchable, printable, is_active, sort_order, version";

    private final NamedParameterJdbcTemplate jdbc;

    CustomFieldStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static Def def(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Def(rs.getObject("id", UUID.class), rs.getString("target"), rs.getString("key"), rs.getString("label"), rs.getString("type"), rs.getString("options"), rs.getBoolean("required"), rs.getBoolean("searchable"), rs.getBoolean("printable"),
                rs.getBoolean("is_active"), rs.getInt("sort_order"), rs.getLong("version"));
    }

    public List<Target> targets() {
        return jdbc.query("select code, label, table_name, lock_expr from custom_field_target order by sort_order, code", (rs, n) -> new Target(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4)));
    }

    public Optional<Target> target(String code) {
        return targets().stream().filter(t -> t.code().equals(code)).findFirst();
    }

    public List<Def> defs(UUID tenantId, String target, Boolean active) {
        MapSqlParameterSource p = new MapSqlParameterSource("t", tenantId);
        String f = "";
        if (target != null) {
            f += " and target = :target";
            p.addValue("target", target);
        }
        if (active != null) {
            f += " and is_active = :a";
            p.addValue("a", active);
        }
        return jdbc.query("select " + DEF_COLUMNS + " from custom_field_def where tenant_id = :t" + f + " order by target, sort_order, label", p, (rs, n) -> def(rs));
    }

    public Optional<Def> find(UUID tenantId, UUID id) {
        return jdbc.query("select " + DEF_COLUMNS + " from custom_field_def where tenant_id = :t and id = :id", new MapSqlParameterSource("t", tenantId).addValue("id", id), (rs, n) -> def(rs)).stream().findFirst();
    }

    public boolean keyTaken(UUID tenantId, String target, String key) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from custom_field_def where tenant_id = :t and target = :g and key = :k)", new MapSqlParameterSource("t", tenantId).addValue("g", target).addValue("k", key), Boolean.class));
    }

    public boolean labelTaken(UUID tenantId, String target, String label, UUID except) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from custom_field_def where tenant_id = :t and target = :g and lower(label) = lower(:l) and (cast(:x as uuid) is null or id <> :x))",
                new MapSqlParameterSource("t", tenantId).addValue("g", target).addValue("l", label).addValue("x", except), Boolean.class));
    }

    public int nextSort(UUID tenantId, String target) {
        return jdbc.queryForObject("select coalesce(max(sort_order), 0) + 10 from custom_field_def where tenant_id = :t and target = :g", new MapSqlParameterSource("t", tenantId).addValue("g", target), Integer.class);
    }

    public void insert(UUID tenantId, Def d, UUID by, Instant now) {
        jdbc.update("insert into custom_field_def (id, tenant_id, target, key, label, type, options, required, searchable, printable, is_active, sort_order, created_at, created_by, updated_at, updated_by) values (:id, :t, :g, :k, :l, :ty, cast(:o as jsonb), :r, :s, :p, true, :so, :now, :by, :now, :by)",
                new MapSqlParameterSource("id", d.id()).addValue("t", tenantId).addValue("g", d.target()).addValue("k", d.key()).addValue("l", d.label()).addValue("ty", d.type()).addValue("o", d.options()).addValue("r", d.required()).addValue("s", d.searchable())
                        .addValue("p", d.printable()).addValue("so", d.sortOrder()).addValue("now", Timestamp.from(now)).addValue("by", by));
    }

    public boolean update(UUID tenantId, Def d, long version, UUID by, Instant now) {
        return jdbc.update("update custom_field_def set label = :l, options = cast(:o as jsonb), required = :r, searchable = :s, printable = :p, is_active = :a, sort_order = :so, updated_at = :now, updated_by = :by, version = version + 1 where tenant_id = :t and id = :id and version = :v",
                new MapSqlParameterSource("l", d.label()).addValue("o", d.options()).addValue("r", d.required()).addValue("s", d.searchable()).addValue("p", d.printable()).addValue("a", d.active()).addValue("so", d.sortOrder()).addValue("now", Timestamp.from(now))
                        .addValue("by", by).addValue("t", tenantId).addValue("id", d.id()).addValue("v", version)) == 1;
    }

    public long valueCount(UUID tenantId, UUID fieldId) {
        return jdbc.queryForObject("select count(*) from custom_field_value where tenant_id = :t and field_id = :f", new MapSqlParameterSource("t", tenantId).addValue("f", fieldId), Long.class);
    }

    // ---------------------------------------------------------------- values

    public boolean recordExists(UUID tenantId, Target target, UUID recordId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from " + target.table() + " where tenant_id = :t and id = :id)", new MapSqlParameterSource("t", tenantId).addValue("id", recordId), Boolean.class));
    }

    /** True once the record's own row says it can no longer change. */
    public boolean recordLocked(UUID tenantId, Target target, UUID recordId) {
        if (target.lockExpr() == null) {
            return false;
        }
        return Boolean.TRUE.equals(jdbc.queryForObject("select coalesce((select " + target.lockExpr() + " from " + target.table() + " where tenant_id = :t and id = :id), false)", new MapSqlParameterSource("t", tenantId).addValue("id", recordId), Boolean.class));
    }

    public List<Value> values(UUID tenantId, UUID recordId) {
        return jdbc.query("select field_id, value_text, value_number, value_date from custom_field_value where tenant_id = :t and record_id = :r", new MapSqlParameterSource("t", tenantId).addValue("r", recordId),
                (rs, n) -> new Value(rs.getObject(1, UUID.class), rs.getString(2), rs.getBigDecimal(3), rs.getDate(4) == null ? null : rs.getDate(4).toLocalDate()));
    }

    public void upsert(UUID tenantId, UUID fieldId, UUID recordId, String text, BigDecimal number, java.time.LocalDate date, UUID by, Instant now) {
        jdbc.update("insert into custom_field_value (field_id, record_id, tenant_id, value_text, value_number, value_date, updated_at, updated_by) values (:f, :r, :t, :vt, :vn, :vd, :now, :by) "
                + "on conflict (field_id, record_id) do update set value_text = :vt, value_number = :vn, value_date = :vd, updated_at = :now, updated_by = :by, version = custom_field_value.version + 1",
                new MapSqlParameterSource("f", fieldId).addValue("r", recordId).addValue("t", tenantId).addValue("vt", text).addValue("vn", number).addValue("vd", date == null ? null : Date.valueOf(date)).addValue("now", Timestamp.from(now)).addValue("by", by));
    }

    public void delete(UUID tenantId, UUID fieldId, UUID recordId) {
        jdbc.update("delete from custom_field_value where tenant_id = :t and field_id = :f and record_id = :r", new MapSqlParameterSource("t", tenantId).addValue("f", fieldId).addValue("r", recordId));
    }

    /** Records whose value for the field matches: text contains, number or date equals. */
    public List<Hit> search(UUID tenantId, Def field, String text, BigDecimal number, java.time.LocalDate date, int limit) {
        MapSqlParameterSource p = new MapSqlParameterSource("t", tenantId).addValue("f", field.id()).addValue("lim", limit);
        String where;
        if (text != null) {
            where = "lower(value_text) like :q";
            p.addValue("q", "%" + text.toLowerCase().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%");
        } else if (number != null) {
            where = "value_number = :n";
            p.addValue("n", number);
        } else {
            where = "value_date = :d";
            p.addValue("d", Date.valueOf(date));
        }
        return jdbc.query("select record_id, field_id, value_text, value_number, value_date from custom_field_value where tenant_id = :t and field_id = :f and " + where + " order by updated_at desc limit :lim", p,
                (rs, n) -> new Hit(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getBigDecimal(4), rs.getDate(5) == null ? null : rs.getDate(5).toLocalDate()));
    }
}

package com.setupsworks.marunthagam.modules.platform.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Plain JDBC on the release tables (feature_flag, feature_flag_tenant, tenant_release_channel, desktop_release,
 * rollout_stage, release_channel, platform_change). Shared tables are written only in the platform realm (RLS).
 */
@Repository
public class ReleaseStore {

    public record PlatformFlag(String code, String name, String description, boolean enabled, boolean earlyAccessEnabled,
            long overrides, long version, Instant updatedAt) {
    }

    public record PlatformFlagOverride(UUID tenantId, String tenantName, String tenantCode, boolean enabled, Instant setAt) {
    }

    public record PlatformTenant(UUID id, String name, String code, String channel) {
    }

    public record DesktopRelease(UUID id, String appVersion, String channel, String notes, String status, int rolloutPercent,
            String haltReason, Instant createdAt, Instant updatedAt, long version) {
    }

    public record PlatformChange(UUID id, Instant at, String staffName, String action, String subject, String summary) {
    }

    public record PlatformChoice(String code, String label) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    ReleaseStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static Timestamp ts(Instant i) {
        return Timestamp.from(i);
    }

    // ---------------------------------------------------------------- flags
    private static final String FLAG_SELECT = """
            select f.code, f.name, f.description, f.enabled, f.early_access_enabled, f.updated_at, f.version,
                   (select count(*) from feature_flag_tenant t where t.flag_code = f.code) as overrides
            from feature_flag f""";

    private static PlatformFlag flag(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
        return new PlatformFlag(rs.getString("code"), rs.getString("name"), rs.getString("description"),
                rs.getBoolean("enabled"), rs.getBoolean("early_access_enabled"), rs.getLong("overrides"),
                rs.getLong("version"), rs.getTimestamp("updated_at").toInstant());
    }

    public List<PlatformFlag> flags() {
        return jdbc.query(FLAG_SELECT + " order by f.code", ReleaseStore::flag);
    }

    public Optional<PlatformFlag> flag(String code) {
        return jdbc.query(FLAG_SELECT + " where f.code = :c", new MapSqlParameterSource("c", code), ReleaseStore::flag)
                .stream().findFirst();
    }

    public boolean insertFlag(String code, String name, String description, boolean enabled, boolean early,
            UUID by, Instant now) {
        return jdbc.update("""
                insert into feature_flag (code, name, description, enabled, early_access_enabled, created_at,
                    created_by, updated_at, updated_by, version)
                values (:c, :n, :d, :e, :ea, :now, :by, :now, :by, 1) on conflict (code) do nothing""",
                new MapSqlParameterSource("c", code).addValue("n", name).addValue("d", description)
                        .addValue("e", enabled).addValue("ea", early).addValue("now", ts(now)).addValue("by", by)) == 1;
    }

    /** Changes a flag only if it still has {@code version}; true when it did. */
    public boolean updateFlag(String code, long version, String name, String description, boolean enabled,
            boolean early, UUID by, Instant now) {
        return jdbc.update("""
                update feature_flag set name = :n, description = :d, enabled = :e, early_access_enabled = :ea,
                    updated_at = :now, updated_by = :by, version = version + 1
                where code = :c and version = :v""",
                new MapSqlParameterSource("c", code).addValue("v", version).addValue("n", name)
                        .addValue("d", description).addValue("e", enabled).addValue("ea", early)
                        .addValue("now", ts(now)).addValue("by", by)) == 1;
    }

    public List<PlatformFlagOverride> overrides(String code) {
        return jdbc.query("""
                select o.tenant_id, t.name, t.code, o.enabled, o.set_at from feature_flag_tenant o
                join tenant t on t.id = o.tenant_id where o.flag_code = :c order by t.name, t.id""",
                new MapSqlParameterSource("c", code), (rs, i) -> new PlatformFlagOverride(rs.getObject("tenant_id", UUID.class),
                        rs.getString("name"), rs.getString("code"), rs.getBoolean("enabled"),
                        rs.getTimestamp("set_at").toInstant()));
    }

    public void upsertOverride(String code, UUID tenantId, boolean enabled, UUID by, Instant now) {
        jdbc.update("""
                insert into feature_flag_tenant (flag_code, tenant_id, enabled, set_by, set_at)
                values (:c, :t, :e, :by, :now)
                on conflict (flag_code, tenant_id) do update set enabled = :e, set_by = :by, set_at = :now""",
                new MapSqlParameterSource("c", code).addValue("t", tenantId).addValue("e", enabled)
                        .addValue("by", by).addValue("now", ts(now)));
    }

    public boolean deleteOverride(String code, UUID tenantId) {
        return jdbc.update("delete from feature_flag_tenant where flag_code = :c and tenant_id = :t",
                new MapSqlParameterSource("c", code).addValue("t", tenantId)) == 1;
    }

    // ---------------------------------------------------------------- tenants and channels
    /** Tenants by name or code (case-insensitive contains), newest first, at most {@code limit}. */
    public List<PlatformTenant> tenants(String q, int limit) {
        return jdbc.query("""
                select t.id, t.name, t.code, coalesce(c.channel, 'STABLE') as channel from tenant t
                join platform_customer_usage() u on u.tenant_id = t.id
                left join tenant_release_channel c on c.tenant_id = t.id
                where :q = '' or lower(t.name) like :like or lower(t.code) like :like
                order by t.created_at desc, t.id desc limit :limit""",
                new MapSqlParameterSource("q", q).addValue("like", "%" + q.toLowerCase() + "%")
                        .addValue("limit", limit),
                (rs, i) -> new PlatformTenant(rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("code"),
                        rs.getString("channel")));
    }

    public Optional<PlatformTenant> tenant(UUID id) {
        return jdbc.query("""
                select t.id, t.name, t.code, coalesce(c.channel, 'STABLE') as channel from tenant t
                left join tenant_release_channel c on c.tenant_id = t.id where t.id = :id""",
                new MapSqlParameterSource("id", id), (rs, i) -> new PlatformTenant(rs.getObject("id", UUID.class),
                        rs.getString("name"), rs.getString("code"), rs.getString("channel"))).stream().findFirst();
    }

    public void setChannel(UUID tenantId, String channel, UUID by, Instant now) {
        jdbc.update("""
                insert into tenant_release_channel (tenant_id, channel, set_by, set_at) values (:t, :c, :by, :now)
                on conflict (tenant_id) do update set channel = :c, set_by = :by, set_at = :now""",
                new MapSqlParameterSource("t", tenantId).addValue("c", channel).addValue("by", by)
                        .addValue("now", ts(now)));
    }

    /** The current tenant's channel; STABLE when none was set. */
    public String channelOf(UUID tenantId) {
        return jdbc.query("select channel from tenant_release_channel where tenant_id = :t",
                new MapSqlParameterSource("t", tenantId), (rs, i) -> rs.getString("channel")).stream().findFirst()
                .orElse("STABLE");
    }

    /** The current tenant's overrides by flag code. */
    public java.util.Map<String, Boolean> overridesOf(UUID tenantId) {
        java.util.Map<String, Boolean> map = new java.util.HashMap<>();
        jdbc.query("select flag_code, enabled from feature_flag_tenant where tenant_id = :t",
                new MapSqlParameterSource("t", tenantId), rs -> {
                    map.put(rs.getString("flag_code"), rs.getBoolean("enabled"));
                });
        return map;
    }

    public List<PlatformChoice> channels() {
        return jdbc.query("select code, label from release_channel order by sort_order",
                (rs, i) -> new PlatformChoice(rs.getString("code"), rs.getString("label")));
    }

    public List<Integer> stages() {
        return jdbc.query("select percent from rollout_stage order by sort_order", (rs, i) -> rs.getInt("percent"));
    }

    // ---------------------------------------------------------------- desktop releases
    private static final String RELEASE_SELECT = """
            select id, app_version, channel, notes, status, rollout_percent, halt_reason, created_at, updated_at,
                   version from desktop_release""";

    private static DesktopRelease release(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
        return new DesktopRelease(rs.getObject("id", UUID.class), rs.getString("app_version"), rs.getString("channel"),
                rs.getString("notes"), rs.getString("status"), rs.getInt("rollout_percent"),
                rs.getString("halt_reason"), rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("updated_at").toInstant(), rs.getLong("version"));
    }

    public List<DesktopRelease> releases() {
        return jdbc.query(RELEASE_SELECT + " order by created_at desc, id desc", ReleaseStore::release);
    }

    public Optional<DesktopRelease> release(UUID id) {
        return jdbc.query(RELEASE_SELECT + " where id = :id", new MapSqlParameterSource("id", id),
                ReleaseStore::release).stream().findFirst();
    }

    public boolean insertRelease(UUID id, String appVersion, String channel, String notes, UUID by, Instant now) {
        return jdbc.update("""
                insert into desktop_release (id, app_version, channel, notes, created_at, created_by, updated_at,
                    updated_by)
                values (:id, :v, :c, :n, :now, :by, :now, :by) on conflict (app_version, channel) do nothing""",
                new MapSqlParameterSource("id", id).addValue("v", appVersion).addValue("c", channel)
                        .addValue("n", notes).addValue("now", ts(now)).addValue("by", by)) == 1;
    }

    /** Moves a release only if it still has {@code version}; true when it did. */
    public boolean moveRelease(UUID id, long version, String status, int percent, String haltReason, UUID by,
            Instant now) {
        return jdbc.update("""
                update desktop_release set status = :s, rollout_percent = :p, halt_reason = :h, updated_at = :now,
                    updated_by = :by, version = version + 1
                where id = :id and version = :v""",
                new MapSqlParameterSource("id", id).addValue("v", version).addValue("s", status)
                        .addValue("p", percent).addValue("h", haltReason).addValue("now", ts(now))
                        .addValue("by", by)) == 1;
    }

    // ---------------------------------------------------------------- change log
    public void logChange(UUID staffId, String action, String subject, String summary, Instant now) {
        jdbc.update("""
                insert into platform_change (id, at, staff_id, action, subject, summary)
                values (:id, :now, :s, :a, :subj, :sum)""",
                new MapSqlParameterSource("id", com.setupsworks.marunthagam.common.persistence.Uuids.v7())
                        .addValue("now", ts(now)).addValue("s", staffId).addValue("a", action)
                        .addValue("subj", subject).addValue("sum", summary));
    }

    public List<PlatformChange> changes(int limit) {
        return jdbc.query("""
                select c.id, c.at, u.full_name, c.action, c.subject, c.summary from platform_change c
                join platform_user u on u.id = c.staff_id order by c.at desc, c.id desc limit :limit""",
                new MapSqlParameterSource("limit", limit), (rs, i) -> new PlatformChange(rs.getObject("id", UUID.class),
                        rs.getTimestamp("at").toInstant(), rs.getString("full_name"), rs.getString("action"),
                        rs.getString("subject"), rs.getString("summary")));
    }
}

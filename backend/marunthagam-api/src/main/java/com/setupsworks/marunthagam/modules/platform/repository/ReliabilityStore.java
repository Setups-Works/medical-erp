package com.setupsworks.marunthagam.modules.platform.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Reliability data over plain JDBC (PLT-41, PLT-43, SEC-15): tiers, settings, point-in-time status, backup copies, restore drills, performance budgets and measurements. Platform data: no tenant. */
@Repository
public class ReliabilityStore {

    public record Tier(String code, String label, double availabilityPct, int rpoMinutes, int rtoMinutes) {
    }

    public record Setting(String code, String label, Integer intValue, String textValue, String unit, long version) {
    }

    public record Pitr(Instant earliestRestorePoint, int archiveLagMinutes, Instant reportedAt) {
    }

    public record Backup(UUID id, String status, Instant finishedAt, Long sizeBytes, boolean uploaded) {
    }

    public record Copy(UUID id, UUID backupRunId, String region, boolean encrypted, String keyRef, Instant immutableUntil, boolean deletionProtected, boolean separateCredentials, Instant verifiedAt) {
    }

    public record Drill(UUID id, UUID backupRunId, Instant startedAt, Instant finishedAt, int durationSeconds, boolean passed, int rtoTargetMinutes, String note, String by) {
    }

    public record Budget(String code, String label, Integer percentile, int thresholdMs, String measuredOn) {
    }

    public record Measurement(UUID id, String budgetCode, double valueMs, String buildRef, String source, Instant measuredAt) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    ReliabilityStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static Instant at(Timestamp t) {
        return t == null ? null : t.toInstant();
    }

    private static Timestamp ts(Instant i) {
        return i == null ? null : Timestamp.from(i);
    }

    public List<Tier> tiers() {
        return jdbc.query("select code, label, availability_pct, rpo_minutes, rto_minutes from dr_tier order by sort_order", (rs, n) -> new Tier(rs.getString(1), rs.getString(2), rs.getDouble(3), rs.getInt(4), rs.getInt(5)));
    }

    public List<Setting> settings() {
        return jdbc.query("select code, label, int_value, text_value, unit, version from reliability_setting order by code", (rs, n) -> new Setting(rs.getString(1), rs.getString(2), (Integer) rs.getObject(3), rs.getString(4), rs.getString(5), rs.getLong(6)));
    }

    public Optional<Setting> setting(String code) {
        return settings().stream().filter(s -> s.code().equals(code)).findFirst();
    }

    public boolean updateSetting(String code, long version, Integer intValue, String textValue, UUID by, Instant now) {
        return jdbc.update("update reliability_setting set int_value = :i, text_value = :t, updated_at = :now, updated_by = :by, version = version + 1 where code = :c and version = :v",
                new MapSqlParameterSource("i", intValue).addValue("t", textValue).addValue("now", ts(now)).addValue("by", by).addValue("c", code).addValue("v", version)) == 1;
    }

    public Optional<Pitr> pitr() {
        return jdbc.query("select earliest_restore_point, archive_lag_minutes, reported_at from pitr_status where id = 1", (rs, n) -> new Pitr(at(rs.getTimestamp(1)), rs.getInt(2), at(rs.getTimestamp(3)))).stream().findFirst();
    }

    public void savePitr(Instant earliest, int lagMinutes, UUID by, Instant now) {
        jdbc.update("insert into pitr_status (id, earliest_restore_point, archive_lag_minutes, reported_at, reported_by) values (1, :e, :l, :now, :by) on conflict (id) do update set earliest_restore_point = :e, archive_lag_minutes = :l, reported_at = :now, reported_by = :by",
                new MapSqlParameterSource("e", ts(earliest)).addValue("l", lagMinutes).addValue("now", ts(now)).addValue("by", by));
    }

    public List<Backup> backups(int limit) {
        return jdbc.query("select id, status, finished_at, size_bytes, uploaded from backup_run order by finished_at desc, id limit :l", new MapSqlParameterSource("l", limit),
                (rs, n) -> new Backup(rs.getObject(1, UUID.class), rs.getString(2), at(rs.getTimestamp(3)), (Long) rs.getObject(4), rs.getBoolean(5)));
    }

    public boolean backupExists(UUID id) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from backup_run where id = :id)", new MapSqlParameterSource("id", id), Boolean.class));
    }

    public List<Copy> copies(List<UUID> runIds) {
        if (runIds.isEmpty()) {
            return List.of();
        }
        return jdbc.query("select id, backup_run_id, region, encrypted, key_ref, immutable_until, deletion_protected, separate_credentials, verified_at from backup_copy where backup_run_id in (:ids) order by region",
                new MapSqlParameterSource("ids", runIds), (rs, n) -> new Copy(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getBoolean(4), rs.getString(5), at(rs.getTimestamp(6)), rs.getBoolean(7), rs.getBoolean(8), at(rs.getTimestamp(9))));
    }

    public Optional<Copy> findCopy(UUID id) {
        return jdbc.query("select id, backup_run_id, region, encrypted, key_ref, immutable_until, deletion_protected, separate_credentials, verified_at from backup_copy where id = :id", new MapSqlParameterSource("id", id),
                (rs, n) -> new Copy(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getBoolean(4), rs.getString(5), at(rs.getTimestamp(6)), rs.getBoolean(7), rs.getBoolean(8), at(rs.getTimestamp(9)))).stream().findFirst();
    }

    /** One copy per backup and region: recording it again replaces what was recorded. */
    public void saveCopy(Copy c, UUID by) {
        jdbc.update("insert into backup_copy (id, backup_run_id, region, encrypted, key_ref, immutable_until, deletion_protected, separate_credentials, verified_at, recorded_by) values (:id, :run, :r, :enc, :key, :lock, :del, :sep, :ver, :by) "
                + "on conflict (backup_run_id, region) do update set encrypted = :enc, key_ref = :key, immutable_until = :lock, deletion_protected = :del, separate_credentials = :sep, verified_at = :ver, recorded_by = :by",
                new MapSqlParameterSource("id", c.id()).addValue("run", c.backupRunId()).addValue("r", c.region()).addValue("enc", c.encrypted()).addValue("key", c.keyRef()).addValue("lock", ts(c.immutableUntil())).addValue("del", c.deletionProtected())
                        .addValue("sep", c.separateCredentials()).addValue("ver", ts(c.verifiedAt())).addValue("by", by));
    }

    public Optional<Drill> findDrill(UUID id) {
        return jdbc.query(DRILL_SQL + " where d.id = :id", new MapSqlParameterSource("id", id), (rs, n) -> drill(rs)).stream().findFirst();
    }

    private static final String DRILL_SQL = "select d.id, d.backup_run_id, d.started_at, d.finished_at, d.duration_seconds, d.passed, d.rto_target_minutes, d.note, p.full_name from restore_drill d left join platform_user p on p.id = d.recorded_by";

    private static Drill drill(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Drill(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), at(rs.getTimestamp(3)), at(rs.getTimestamp(4)), rs.getInt(5), rs.getBoolean(6), rs.getInt(7), rs.getString(8), rs.getString(9));
    }

    public List<Drill> drills(int limit) {
        return jdbc.query(DRILL_SQL + " order by d.finished_at desc, d.id limit :l", new MapSqlParameterSource("l", limit), (rs, n) -> drill(rs));
    }

    public void insertDrill(UUID id, UUID backupRunId, Instant started, Instant finished, boolean passed, int rtoTargetMinutes, String note, UUID by) {
        jdbc.update("insert into restore_drill (id, backup_run_id, started_at, finished_at, passed, rto_target_minutes, note, recorded_by) values (:id, :run, :s, :f, :p, :rto, :note, :by)",
                new MapSqlParameterSource("id", id).addValue("run", backupRunId).addValue("s", ts(started)).addValue("f", ts(finished)).addValue("p", passed).addValue("rto", rtoTargetMinutes).addValue("note", note).addValue("by", by));
    }

    public List<Budget> budgets() {
        return jdbc.query("select code, label, percentile, threshold_ms, measured_on from perf_budget order by sort_order", (rs, n) -> new Budget(rs.getString(1), rs.getString(2), (Integer) rs.getObject(3) == null ? null : rs.getInt(3), rs.getInt(4), rs.getString(5)));
    }

    public List<Measurement> measurements(String budgetCode, int limit) {
        return jdbc.query("select id, budget_code, value_ms, build_ref, source, measured_at from perf_measurement where budget_code = :c order by measured_at desc, id limit :l", new MapSqlParameterSource("c", budgetCode).addValue("l", limit),
                (rs, n) -> new Measurement(rs.getObject(1, UUID.class), rs.getString(2), rs.getDouble(3), rs.getString(4), rs.getString(5), at(rs.getTimestamp(6))));
    }

    public boolean measurementExists(UUID id) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from perf_measurement where id = :id)", new MapSqlParameterSource("id", id), Boolean.class));
    }

    public void insertMeasurement(UUID id, String budgetCode, double valueMs, String buildRef, String source, Instant at, UUID by) {
        jdbc.update("insert into perf_measurement (id, budget_code, value_ms, build_ref, source, measured_at, recorded_by) values (:id, :c, :v, :b, :s, :at, :by)",
                new MapSqlParameterSource("id", id).addValue("c", budgetCode).addValue("v", valueMs).addValue("b", buildRef).addValue("s", source).addValue("at", ts(at)).addValue("by", by));
    }
}

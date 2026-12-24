package com.setupsworks.marunthagam.modules.reporting.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * {@code export_job}, {@code export_schedule} and the data classes over plain JDBC (Export centre). Tenant tables run under the caller's RLS tenant and filter on {@code tenant_id} too; another tenant's
 * row is simply not found. The scheduler's {@link #dueSchedules} reads across tenants and is called as the system.
 */
@Repository
public class ExportStore {

    public record DataClass(String code, String label, int rank, boolean approvalRequired) {
    }

    public record FieldClass(String sourceCode, String column, String dataClass) {
    }

    /** {@code filters} / {@code recipients} are JSON as stored. {@code createdByName} comes from the person's record. */
    public record Job(UUID id, String kind, String sourceCode, String format, String filters, String status, String dataClass, Long rowCount, UUID fileId, String fileName, Long sizeBytes, String message,
            UUID approvalId, UUID scheduleId, boolean bulk, Instant expiresAt, Instant createdAt, UUID createdBy, String createdByName, Instant updatedAt, long version) {
    }

    public record Schedule(UUID id, String name, String sourceCode, String format, String filters, String period, String frequency, Integer runDay, int runHour, String recipients, boolean active,
            Instant nextRunAt, Instant lastRunAt, String lastStatus, String lastMessage, Instant createdAt, UUID createdBy, String createdByName, long version) {
    }

    public record Due(UUID tenantId, UUID id, UUID createdBy) {
    }

    private static final String JOB_COLUMNS = """
            j.id, j.kind, j.source_code, j.format, j.filters::text as filters, j.status, j.data_class, j.row_count, j.file_id, j.file_name, j.size_bytes, j.message, j.approval_id, j.schedule_id, j.bulk,
            j.expires_at, j.created_at, j.created_by, u.full_name as created_by_name, j.updated_at, j.version""";
    private static final String JOB_FROM = " from export_job j left join app_user u on u.id = j.created_by ";

    private static final RowMapper<Job> JOB = (rs, n) -> new Job(rs.getObject("id", UUID.class), rs.getString("kind"), rs.getString("source_code"), rs.getString("format"), rs.getString("filters"),
            rs.getString("status"), rs.getString("data_class"), (Long) rs.getObject("row_count"), rs.getObject("file_id", UUID.class), rs.getString("file_name"), (Long) rs.getObject("size_bytes"),
            rs.getString("message"), rs.getObject("approval_id", UUID.class), rs.getObject("schedule_id", UUID.class), rs.getBoolean("bulk"), instant(rs.getTimestamp("expires_at")),
            rs.getTimestamp("created_at").toInstant(), rs.getObject("created_by", UUID.class), rs.getString("created_by_name"), rs.getTimestamp("updated_at").toInstant(), rs.getLong("version"));

    private static final String SCHEDULE_COLUMNS = """
            s.id, s.name, s.source_code, s.format, s.filters::text as filters, s.period, s.frequency, s.run_day, s.run_hour, s.recipients::text as recipients, s.active, s.next_run_at, s.last_run_at,
            s.last_status, s.last_message, s.created_at, s.created_by, u.full_name as created_by_name, s.version""";
    private static final String SCHEDULE_FROM = " from export_schedule s left join app_user u on u.id = s.created_by ";

    private static final RowMapper<Schedule> SCHEDULE = (rs, n) -> new Schedule(rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("source_code"), rs.getString("format"),
            rs.getString("filters"), rs.getString("period"), rs.getString("frequency"), (Integer) rs.getObject("run_day"), rs.getInt("run_hour"), rs.getString("recipients"), rs.getBoolean("active"),
            rs.getTimestamp("next_run_at").toInstant(), instant(rs.getTimestamp("last_run_at")), rs.getString("last_status"), rs.getString("last_message"), rs.getTimestamp("created_at").toInstant(),
            rs.getObject("created_by", UUID.class), rs.getString("created_by_name"), rs.getLong("version"));

    private final NamedParameterJdbcTemplate jdbc;

    ExportStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // ---------------------------------------------------------------- data classes

    public List<DataClass> classes() {
        return jdbc.query("select code, label, rank, approval_required from data_class order by rank", (rs, n) -> new DataClass(rs.getString("code"), rs.getString("label"), rs.getInt("rank"), rs.getBoolean("approval_required")));
    }

    public List<FieldClass> fieldClasses() {
        return jdbc.query("select source_code, column_name, data_class from export_field_class order by source_code, column_name", (rs, n) -> new FieldClass(rs.getString("source_code"), rs.getString("column_name"), rs.getString("data_class")));
    }

    /** The highest class among the listed columns of these sources; INTERNAL when none is listed. */
    public DataClass highestClass(Collection<String> sources) {
        if (sources.isEmpty()) {
            return classes().stream().filter(c -> c.code().equals("INTERNAL")).findFirst().orElseThrow();
        }
        return jdbc.query("""
                select c.code, c.label, c.rank, c.approval_required from data_class c
                where c.code = coalesce((select f.data_class from export_field_class f join data_class d on d.code = f.data_class where f.source_code in (:sources) order by d.rank desc limit 1), 'INTERNAL')""",
                new MapSqlParameterSource("sources", sources), (rs, n) -> new DataClass(rs.getString("code"), rs.getString("label"), rs.getInt("rank"), rs.getBoolean("approval_required"))).get(0);
    }

    // ---------------------------------------------------------------- jobs

    public void insertJob(UUID tenantId, UUID id, String kind, String sourceCode, String format, String filtersJson, String status, String dataClass, UUID scheduleId, UUID userId, Instant now) {
        jdbc.update("""
                insert into export_job (id, tenant_id, kind, source_code, format, filters, status, data_class, schedule_id, created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :kind, :source, :format, cast(:filters as jsonb), :status, :class, :schedule, :now, :user, :now, :user)""",
                new MapSqlParameterSource("id", id).addValue("tenantId", tenantId).addValue("kind", kind).addValue("source", sourceCode).addValue("format", format).addValue("filters", filtersJson)
                        .addValue("status", status).addValue("class", dataClass).addValue("schedule", scheduleId).addValue("now", Timestamp.from(now)).addValue("user", userId));
    }

    public Optional<Job> findJob(UUID tenantId, UUID id) {
        return jdbc.query("select " + JOB_COLUMNS + JOB_FROM + "where j.tenant_id = :t and j.id = :id", new MapSqlParameterSource("t", tenantId).addValue("id", id), JOB).stream().findFirst();
    }

    public void setApproval(UUID tenantId, UUID id, UUID approvalId, Instant now) {
        jdbc.update("update export_job set approval_id = :a, updated_at = :now, version = version + 1 where tenant_id = :t and id = :id",
                new MapSqlParameterSource("a", approvalId).addValue("now", Timestamp.from(now)).addValue("t", tenantId).addValue("id", id));
    }

    /** Moves a job to a status that carries no file (APPROVED, REJECTED, CANCELLED, FAILED); false when it was not in one of {@code from}. */
    public boolean setStatus(UUID tenantId, UUID id, Collection<String> from, String status, String message, Instant now, UUID by) {
        return jdbc.update("update export_job set status = :s, message = :m, updated_at = :now, updated_by = :by, version = version + 1 where tenant_id = :t and id = :id and status in (:from)",
                new MapSqlParameterSource("s", status).addValue("m", message).addValue("now", Timestamp.from(now)).addValue("by", by).addValue("t", tenantId).addValue("id", id).addValue("from", from)) == 1;
    }

    public void setReady(UUID tenantId, UUID id, UUID fileId, String fileName, long size, long rows, boolean bulk, Instant expiresAt, Instant now, UUID by) {
        jdbc.update("""
                update export_job set status = 'READY', file_id = :f, file_name = :n, size_bytes = :size, row_count = :rows, bulk = :bulk, expires_at = :exp, message = null, updated_at = :now, updated_by = :by,
                       version = version + 1 where tenant_id = :t and id = :id""",
                new MapSqlParameterSource("f", fileId).addValue("n", fileName).addValue("size", size).addValue("rows", rows).addValue("bulk", bulk).addValue("exp", Timestamp.from(expiresAt))
                        .addValue("now", Timestamp.from(now)).addValue("by", by).addValue("t", tenantId).addValue("id", id));
    }

    /** Jobs the person made that finished (READY) since {@code since}: the "many exports in an hour" check. */
    public long readyJobsSince(UUID tenantId, UUID userId, Instant since) {
        return jdbc.queryForObject("select count(*) from export_job where tenant_id = :t and created_by = :u and status = 'READY' and updated_at >= :since",
                new MapSqlParameterSource("t", tenantId).addValue("u", userId).addValue("since", Timestamp.from(since)), Long.class);
    }

    public record JobPage(List<Job> rows, long total) {
    }

    public JobPage jobs(UUID tenantId, UUID onlyUser, String status, int offset, int limit) {
        MapSqlParameterSource p = new MapSqlParameterSource("t", tenantId).addValue("u", onlyUser).addValue("s", status).addValue("limit", limit).addValue("offset", offset);
        String where = "where j.tenant_id = :t and (cast(:u as uuid) is null or j.created_by = :u) and (cast(:s as text) is null or j.status = :s) ";
        List<Job> rows = jdbc.query("select " + JOB_COLUMNS + JOB_FROM + where + "order by j.created_at desc, j.id limit :limit offset :offset", p, JOB);
        long total = jdbc.queryForObject("select count(*) from export_job j " + where, p, Long.class);
        return new JobPage(rows, total);
    }

    // ---------------------------------------------------------------- schedules

    public void insertSchedule(UUID tenantId, UUID id, String name, String source, String format, String filtersJson, String period, String frequency, Integer runDay, int runHour, String recipientsJson,
            Instant nextRun, UUID userId, Instant now) {
        jdbc.update("""
                insert into export_schedule (id, tenant_id, name, source_code, format, filters, period, frequency, run_day, run_hour, recipients, active, next_run_at, created_at, created_by, updated_at, updated_by)
                values (:id, :t, :name, :source, :format, cast(:filters as jsonb), :period, :frequency, :day, :hour, cast(:recipients as jsonb), true, :next, :now, :user, :now, :user)""",
                new MapSqlParameterSource("id", id).addValue("t", tenantId).addValue("name", name).addValue("source", source).addValue("format", format).addValue("filters", filtersJson).addValue("period", period)
                        .addValue("frequency", frequency).addValue("day", runDay).addValue("hour", runHour).addValue("recipients", recipientsJson).addValue("next", Timestamp.from(nextRun))
                        .addValue("now", Timestamp.from(now)).addValue("user", userId));
    }

    public Optional<Schedule> findSchedule(UUID tenantId, UUID id) {
        return jdbc.query("select " + SCHEDULE_COLUMNS + SCHEDULE_FROM + "where s.tenant_id = :t and s.id = :id", new MapSqlParameterSource("t", tenantId).addValue("id", id), SCHEDULE).stream().findFirst();
    }

    public List<Schedule> schedules(UUID tenantId, UUID onlyUser) {
        return jdbc.query("select " + SCHEDULE_COLUMNS + SCHEDULE_FROM + "where s.tenant_id = :t and (cast(:u as uuid) is null or s.created_by = :u) order by s.created_at desc, s.id",
                new MapSqlParameterSource("t", tenantId).addValue("u", onlyUser), SCHEDULE);
    }

    /** Returns false when the version moved on. */
    public boolean updateSchedule(UUID tenantId, UUID id, long version, String name, String format, String filtersJson, String period, String frequency, Integer runDay, int runHour, String recipientsJson,
            boolean active, Instant nextRun, Instant now, UUID by) {
        return jdbc.update("""
                update export_schedule set name = :name, format = :format, filters = cast(:filters as jsonb), period = :period, frequency = :frequency, run_day = :day, run_hour = :hour,
                       recipients = cast(:recipients as jsonb), active = :active, next_run_at = :next, updated_at = :now, updated_by = :by, version = version + 1
                where tenant_id = :t and id = :id and version = :version""",
                new MapSqlParameterSource("name", name).addValue("format", format).addValue("filters", filtersJson).addValue("period", period).addValue("frequency", frequency).addValue("day", runDay)
                        .addValue("hour", runHour).addValue("recipients", recipientsJson).addValue("active", active).addValue("next", Timestamp.from(nextRun)).addValue("now", Timestamp.from(now))
                        .addValue("by", by).addValue("t", tenantId).addValue("id", id).addValue("version", version)) == 1;
    }

    public void deactivate(UUID tenantId, UUID id) {
        jdbc.update("update export_schedule set active = false, version = version + 1 where tenant_id = :t and id = :id", new MapSqlParameterSource("t", tenantId).addValue("id", id));
    }

    public long schedulesCount(UUID tenantId) {
        return jdbc.queryForObject("select count(*) from export_schedule where tenant_id = :t", new MapSqlParameterSource("t", tenantId), Long.class);
    }

    public boolean deleteSchedule(UUID tenantId, UUID id) {
        return jdbc.update("delete from export_schedule where tenant_id = :t and id = :id", new MapSqlParameterSource("t", tenantId).addValue("id", id)) == 1;
    }

    public void markRun(UUID tenantId, UUID id, String status, String message, Instant lastRun, Instant nextRun) {
        jdbc.update("update export_schedule set last_run_at = :last, last_status = :s, last_message = :m, next_run_at = :next, version = version + 1 where tenant_id = :t and id = :id",
                new MapSqlParameterSource("last", Timestamp.from(lastRun)).addValue("s", status).addValue("m", message).addValue("next", Timestamp.from(nextRun)).addValue("t", tenantId).addValue("id", id));
    }

    /** Across tenants (call as the system): active schedules whose time has come. */
    public List<Due> dueSchedules(Instant now, int limit) {
        return jdbc.query("select tenant_id, id, created_by from export_schedule where active and next_run_at <= :now order by next_run_at limit :limit",
                new MapSqlParameterSource("now", Timestamp.from(now)).addValue("limit", limit), (rs, n) -> new Due(rs.getObject("tenant_id", UUID.class), rs.getObject("id", UUID.class), rs.getObject("created_by", UUID.class)));
    }

    // ---------------------------------------------------------------- people

    public Optional<String> userName(UUID tenantId, UUID userId) {
        return jdbc.queryForList("select full_name from app_user where id = :u and tenant_id = :t", new MapSqlParameterSource("u", userId).addValue("t", tenantId), String.class).stream().findFirst();
    }

    public List<String> rolesOfActiveUser(UUID tenantId, UUID userId) {
        return jdbc.queryForList("select r.role from user_role r join app_user u on u.id = r.user_id where u.id = :u and u.tenant_id = :t and u.status = 'ACTIVE'",
                new MapSqlParameterSource("u", userId).addValue("t", tenantId), String.class);
    }

    private static Instant instant(Timestamp t) {
        return t == null ? null : t.toInstant();
    }
}

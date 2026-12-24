package com.setupsworks.marunthagam.modules.platform.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * The onboarding pipeline (PLT-28). Businesses come from the {@code tenant} row staff may read and the codes and counts of
 * {@code platform_onboarding_pipeline()}; helpers, templates and nudges are the staff realm's own tables.
 */
@Repository
public class OnboardingPipelineStore {

    public record Step(String code, String label, String route) {
    }

    public record StageTotal(String stage, long businesses, long stuck) {
    }

    public record FunnelTotals(long signedUp, long verified, long live, long firstBills) {
    }

    /** {@code version} is 0 while nobody was ever assigned (no onboarding_case row). */
    public record Row(UUID id, String name, String code, String status, Instant createdAt, String stage, Instant stageSince,
            long bills, long stepsDone, Instant lastActivityAt, boolean trial, LocalDate endsOn, String planName,
            UUID helperId, String helperName, long version, Instant lastNudgeAt) {
    }

    /** What the list shows; null or empty = no filter. Without a stage the finished businesses are left out. */
    public record Filter(String q, String stage, UUID helperId, boolean unassigned, boolean stuckOnly, Instant stuckBefore,
            int firstBills) {
    }

    public record Helper(UUID id, String name) {
    }

    public record Template(String code, String audience, String label, String subject, String body, String whatsappTemplate) {
    }

    public record Nudge(UUID id, UUID tenantId, String templateLabel, String channel, String stage, String sentTo,
            String sentBy, Instant sentAt) {
    }

    public record Contact(String email, String mobile) {
    }

    private static final String FROM = """
              from platform_onboarding_pipeline(:bills) p
              join tenant t on t.id = p.tenant_id
              left join tenant_subscription s on s.tenant_id = t.id
              left join onboarding_case c on c.tenant_id = t.id
              left join platform_user h on h.id = c.helper_id
            """;

    private static final String WHERE = """
             where t.status = 'ACTIVE'
               and (:stage = '' or p.stage = :stage)
               and (:stage <> '' or p.stage <> 'FIRST_BILLS')
               and (:q = '' or lower(t.name) like :like or lower(t.code) like :like)
               and (cast(:helper as uuid) is null or c.helper_id = :helper)
               and (not :unassigned or c.helper_id is null)
               and (not :stuck or (not p.live and p.stage_since <= :stuckBefore))
            """;

    private static final String COLUMNS = """
            select t.id, t.name, t.code, t.status, t.created_at, p.stage, p.stage_since, p.bills, p.steps_done,
                   p.last_activity_at, coalesce(s.is_trial, false) as is_trial, s.ends_on, s.plan_name, c.helper_id,
                   h.full_name as helper_name, coalesce(c.version, 0) as version,
                   (select max(n.sent_at) from onboarding_nudge n where n.tenant_id = t.id) as last_nudge_at
            """;

    private final NamedParameterJdbcTemplate jdbc;

    OnboardingPipelineStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** The steps a business must finish, in order. */
    public List<Step> requiredSteps() {
        return jdbc.query("select code, label, route from onboarding_step where required and available order by sort_order",
                (rs, i) -> new Step(rs.getString("code"), rs.getString("label"), rs.getString("route")));
    }

    public List<StageTotal> stages(int firstBills, Instant stuckBefore) {
        return jdbc.query("""
                select p.stage, count(*) as businesses,
                       count(*) filter (where not p.live and p.stage_since <= :before) as stuck
                  from platform_onboarding_pipeline(:bills) p join tenant t on t.id = p.tenant_id
                 where t.status = 'ACTIVE' group by p.stage""",
                new MapSqlParameterSource("bills", firstBills).addValue("before", Timestamp.from(stuckBefore)),
                (rs, i) -> new StageTotal(rs.getString("stage"), rs.getLong("businesses"), rs.getLong("stuck")));
    }

    /** Every business that signed up since then, suspended ones too: they did sign up. */
    public FunnelTotals funnel(int firstBills, Instant since) {
        return jdbc.queryForObject("""
                select count(*), count(*) filter (where p.verified), count(*) filter (where p.live),
                       count(*) filter (where p.stage = 'FIRST_BILLS')
                  from platform_onboarding_pipeline(:bills) p join tenant t on t.id = p.tenant_id
                 where t.created_at >= :since""",
                new MapSqlParameterSource("bills", firstBills).addValue("since", Timestamp.from(since)),
                (rs, i) -> new FunnelTotals(rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4)));
    }

    public long count(Filter f) {
        Long n = jdbc.queryForObject("select count(*) " + FROM + WHERE, params(f), Long.class);
        return n == null ? 0 : n;
    }

    /** Longest without a move first; live businesses after the ones still in set-up. */
    public List<Row> page(Filter f, int page, int size) {
        return jdbc.query(COLUMNS + FROM + WHERE + " order by p.live, p.stage_since, t.id offset :offset limit :size",
                params(f).addValue("offset", (long) page * size).addValue("size", size), OnboardingPipelineStore::row);
    }

    public Optional<Row> find(UUID tenantId, int firstBills) {
        return jdbc.query(COLUMNS + FROM + " where t.id = :id",
                new MapSqlParameterSource("id", tenantId).addValue("bills", firstBills), OnboardingPipelineStore::row)
                .stream().findFirst();
    }

    private static MapSqlParameterSource params(Filter f) {
        String like = f.q().toLowerCase(java.util.Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return new MapSqlParameterSource("q", f.q()).addValue("like", "%" + like + "%").addValue("stage", f.stage())
                .addValue("helper", f.helperId(), Types.OTHER).addValue("unassigned", f.unassigned())
                .addValue("stuck", f.stuckOnly()).addValue("stuckBefore", Timestamp.from(f.stuckBefore()))
                .addValue("bills", f.firstBills());
    }

    /** Staff who can be a helper: active people, not the sealed break-glass accounts. */
    public List<Helper> helpers() {
        return jdbc.query("select id, full_name from platform_user where active and not break_glass order by full_name, id",
                (rs, i) -> new Helper(rs.getObject("id", UUID.class), rs.getString("full_name")));
    }

    /** False when someone changed it since {@code version}. */
    public boolean assign(UUID tenantId, UUID helperId, long version, UUID by, Instant at) {
        var p = new MapSqlParameterSource("tenant", tenantId).addValue("helper", helperId, Types.OTHER)
                .addValue("by", by).addValue("at", Timestamp.from(at)).addValue("version", version);
        if (version == 0) {
            return jdbc.update("""
                    insert into onboarding_case (tenant_id, helper_id, created_at, created_by, updated_at, updated_by)
                    values (:tenant, :helper, :at, :by, :at, :by) on conflict (tenant_id) do nothing""", p) == 1;
        }
        return jdbc.update("""
                update onboarding_case set helper_id = :helper, updated_at = :at, updated_by = :by, version = version + 1
                 where tenant_id = :tenant and version = :version""", p) == 1;
    }

    public List<Template> templates(String audience) {
        return jdbc.query("""
                select * from onboarding_nudge_template where active and audience = :audience order by sort_order""",
                new MapSqlParameterSource("audience", audience),
                (rs, i) -> new Template(rs.getString("code"), rs.getString("audience"), rs.getString("label"),
                        rs.getString("subject"), rs.getString("body"), rs.getString("whatsapp_template")));
    }

    public Optional<Contact> contact(UUID tenantId) {
        return jdbc.query("select email, mobile from platform_onboarding_contact(:tenant)",
                new MapSqlParameterSource("tenant", tenantId),
                (rs, i) -> new Contact(rs.getString("email"), rs.getString("mobile"))).stream().findFirst();
    }

    /** One message at a time per business: held until the transaction ends. */
    public void lock(UUID tenantId) {
        jdbc.query("select pg_advisory_xact_lock(hashtextextended(:key, 0))",
                new MapSqlParameterSource("key", "onboarding-nudge:" + tenantId), rs -> {
                });
    }

    public void insert(UUID id, UUID tenantId, String template, String channel, String stage, String sentTo, UUID by,
            Instant at) {
        jdbc.update("""
                insert into onboarding_nudge (id, tenant_id, template_code, channel, stage, sent_to, sent_by, sent_at)
                values (:id, :tenant, :template, :channel, :stage, :to, :by, :at)""",
                new MapSqlParameterSource("id", id).addValue("tenant", tenantId).addValue("template", template)
                        .addValue("channel", channel).addValue("stage", stage).addValue("to", sentTo).addValue("by", by)
                        .addValue("at", Timestamp.from(at)));
    }

    private static final String NUDGE = """
            select n.*, m.label as template_label, u.full_name as staff
              from onboarding_nudge n join onboarding_nudge_template m on m.code = n.template_code
              join platform_user u on u.id = n.sent_by
            """;

    public Optional<Nudge> nudge(UUID id) {
        return jdbc.query(NUDGE + " where n.id = :id", new MapSqlParameterSource("id", id), OnboardingPipelineStore::nudge)
                .stream().findFirst();
    }

    /** The latest 50, newest first. */
    public List<Nudge> nudges(UUID tenantId) {
        return jdbc.query(NUDGE + " where n.tenant_id = :tenant order by n.sent_at desc, n.id desc limit 50",
                new MapSqlParameterSource("tenant", tenantId), OnboardingPipelineStore::nudge);
    }

    private static Nudge nudge(ResultSet rs, int i) throws SQLException {
        return new Nudge(rs.getObject("id", UUID.class), rs.getObject("tenant_id", UUID.class),
                rs.getString("template_label"), rs.getString("channel"), rs.getString("stage"), rs.getString("sent_to"),
                rs.getString("staff"), rs.getTimestamp("sent_at").toInstant());
    }

    private static Row row(ResultSet rs, int i) throws SQLException {
        java.sql.Date ends = rs.getDate("ends_on");
        Timestamp nudged = rs.getTimestamp("last_nudge_at");
        return new Row(rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("code"), rs.getString("status"),
                rs.getTimestamp("created_at").toInstant(), rs.getString("stage"),
                rs.getTimestamp("stage_since").toInstant(), rs.getLong("bills"), rs.getLong("steps_done"),
                rs.getTimestamp("last_activity_at").toInstant(), rs.getBoolean("is_trial"),
                ends == null ? null : ends.toLocalDate(), rs.getString("plan_name"), rs.getObject("helper_id", UUID.class),
                rs.getString("helper_name"), rs.getLong("version"), nudged == null ? null : nudged.toInstant());
    }
}

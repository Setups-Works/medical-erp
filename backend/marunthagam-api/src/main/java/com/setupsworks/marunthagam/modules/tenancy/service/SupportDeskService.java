package com.setupsworks.marunthagam.modules.tenancy.service;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.platform.api.PlatformChangeLog;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.PlatformAccess;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

/** Help articles and support tickets (ADM-11) with response and resolution targets and ratings (ADM-17). */
@Service
public class SupportDeskService {

    public static final String USE = "tenancy.support.use";
    public static final String STAFF = "platform.support.manage";

    @Schema(name = "HelpArticle")
    public record Article(String slug, String category, String title, String body) {
    }

    @Schema(name = "SupportPriority")
    public record Priority(String priority, String label, int responseHours, int resolveHours) {
    }

    @Schema(name = "HelpCentre")
    public record HelpCentre(List<Article> articles, List<Priority> priorities) {
    }

    /** {@code overdue}: a target time passed without the reply or the fix it was for. */
    @Schema(name = "SupportTicket")
    public record Ticket(UUID id, long number, String businessName, String subject, String priority, String status,
            Instant createdAt, Instant respondBy, Instant resolveBy, Instant firstResponseAt, boolean overdue,
            boolean escalated, Integer rating) {
    }

    @Schema(name = "SupportMessage")
    public record Message(boolean fromStaff, String authorName, String body, Instant createdAt) {
    }

    @Schema(name = "SupportTickets")
    public record Tickets(List<Ticket> items) {
    }

    @Schema(name = "SupportThread")
    public record Thread(Ticket ticket, List<Message> messages) {
    }

    private final NamedParameterJdbcTemplate jdbc;
    private final PermissionChecker permissions;
    private final PlatformAccess platform;
    private final AuditRecorder audit;
    private final PlatformChangeLog changes;
    private final Clock clock;

    SupportDeskService(NamedParameterJdbcTemplate jdbc, PermissionChecker permissions, PlatformAccess platform,
            AuditRecorder audit, PlatformChangeLog changes, Clock clock) {
        this.jdbc = jdbc;
        this.permissions = permissions;
        this.platform = platform;
        this.audit = audit;
        this.changes = changes;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public HelpCentre helpCentre() {
        permissions.require(USE);
        List<Article> articles = jdbc.query("select * from help_article order by sort_order, slug",
                (rs, i) -> new Article(rs.getString("slug"), rs.getString("category"), rs.getString("title"),
                        rs.getString("body")));
        return new HelpCentre(articles, priorities(TenantContext.requireTenantId()));
    }

    /** The plan's own targets where it has them, else the '*' ones. */
    private List<Priority> priorities(UUID tenantId) {
        return jdbc.query("""
                select distinct on (s.sort_order, s.priority) s.*
                  from support_sla s
                 where s.plan_code = '*' or s.plan_code in
                       (select plan_code from tenant_subscription where tenant_id = :tenantId)
                 order by s.sort_order, s.priority, (s.plan_code = '*')""",
                new MapSqlParameterSource("tenantId", tenantId),
                (rs, i) -> new Priority(rs.getString("priority"), rs.getString("label"), rs.getInt("response_hours"),
                        rs.getInt("resolve_hours")));
    }

    @Transactional(readOnly = true)
    public Tickets mine() {
        permissions.require(USE);
        return new Tickets(tickets("where t.tenant_id = :tenantId order by t.created_at desc limit 200",
                new MapSqlParameterSource("tenantId", TenantContext.requireTenantId())));
    }

    @Transactional(readOnly = true)
    public Tickets queue() {
        platform.require(STAFF);
        return new Tickets(tickets("""
                order by (t.status = 'RESOLVED'), (t.escalated_at is null), t.resolve_by limit 200""",
                new MapSqlParameterSource()));
    }

    @Transactional(readOnly = true)
    public Thread thread(UUID id) {
        permissions.require(USE);
        return load(id, TenantContext.requireTenantId());
    }

    @Transactional(readOnly = true)
    public Thread staffThread(UUID id) {
        platform.require(STAFF);
        return load(id, null);
    }

    @Transactional
    public Thread open(String subject, String priority, String body) {
        permissions.require(USE);
        UUID tenantId = TenantContext.requireTenantId();
        Priority target = priorities(tenantId).stream().filter(p -> p.priority().equals(priority)).findFirst()
                .orElseThrow(() -> new MarunthagamException(HttpStatus.BAD_REQUEST, "TENANCY_SUPPORT_PRIORITY",
                        "Choose a priority."));
        Instant now = clock.instant();
        UUID id = Uuids.v7();
        jdbc.update("""
                insert into support_ticket (id, tenant_id, subject, priority, opened_by, created_at, updated_at,
                    respond_by, resolve_by)
                values (:id, :tenantId, :subject, :priority, :by, :at, :at, :respond, :resolve)""",
                new MapSqlParameterSource("id", id).addValue("tenantId", tenantId).addValue("subject", subject.trim())
                        .addValue("priority", priority).addValue("by", TenantContext.userId().orElseThrow())
                        .addValue("at", Timestamp.from(now))
                        .addValue("respond", Timestamp.from(now.plus(Duration.ofHours(target.responseHours()))))
                        .addValue("resolve", Timestamp.from(now.plus(Duration.ofHours(target.resolveHours())))));
        addMessage(tenantId, id, false, myName(), body, now);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.SUPPORT_TICKET, id, "Support ticket opened"));
        return load(id, tenantId);
    }

    /** A reply from the business reopens a resolved ticket. */
    @Transactional
    public Thread reply(UUID id, String body) {
        permissions.require(USE);
        UUID tenantId = TenantContext.requireTenantId();
        load(id, tenantId);
        Instant now = clock.instant();
        addMessage(tenantId, id, false, myName(), body, now);
        jdbc.update("""
                update support_ticket set status = 'OPEN', resolved_at = null, updated_at = :at, version = version + 1
                 where tenant_id = :tenantId and id = :id""", key(tenantId, id, now));
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SUPPORT_TICKET, id, "Reply added to a support ticket"));
        return load(id, tenantId);
    }

    @Transactional
    public Thread escalate(UUID id) {
        permissions.require(USE);
        UUID tenantId = TenantContext.requireTenantId();
        Ticket ticket = load(id, tenantId).ticket();
        if (!ticket.overdue() || ticket.escalated()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "TENANCY_SUPPORT_NOT_OVERDUE",
                    "A ticket can be escalated once, after its target time has passed.");
        }
        jdbc.update("""
                update support_ticket set escalated_at = :at, updated_at = :at, version = version + 1
                 where tenant_id = :tenantId and id = :id""", key(tenantId, id, clock.instant()));
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SUPPORT_TICKET, id, "Support ticket escalated"));
        return load(id, tenantId);
    }

    @Transactional
    public Thread rate(UUID id, int rating, String comment) {
        permissions.require(USE);
        UUID tenantId = TenantContext.requireTenantId();
        if (!"RESOLVED".equals(load(id, tenantId).ticket().status())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "TENANCY_SUPPORT_NOT_RESOLVED",
                    "Rate the ticket after it is resolved.");
        }
        jdbc.update("""
                update support_ticket set rating = :rating, rating_comment = :comment, updated_at = :at,
                    version = version + 1
                 where tenant_id = :tenantId and id = :id""",
                key(tenantId, id, clock.instant()).addValue("rating", rating)
                        .addValue("comment", comment == null || comment.isBlank() ? null : comment.trim()));
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SUPPORT_TICKET, id, "Support ticket rated " + rating));
        return load(id, tenantId);
    }

    @Transactional
    public Thread answer(UUID id, String body, boolean resolve) {
        platform.require(STAFF);
        UUID staff = platform.requireUserId();
        Ticket ticket = load(id, null).ticket();
        UUID tenantId = jdbc.queryForObject("select tenant_id from support_ticket where id = :id",
                new MapSqlParameterSource("id", id), UUID.class);
        Instant now = clock.instant();
        addMessage(tenantId, id, true, "Marunthagam support", body, now);
        jdbc.update("""
                update support_ticket set status = :status, resolved_at = :resolved,
                    first_response_at = coalesce(first_response_at, :at), updated_at = :at, version = version + 1
                 where tenant_id = :tenantId and id = :id""",
                key(tenantId, id, now).addValue("status", resolve ? "RESOLVED" : "WAITING")
                        .addValue("resolved", resolve ? Timestamp.from(now) : null, java.sql.Types.TIMESTAMP));
        changes.record("SUPPORT_TICKET_ANSWERED", staff.toString(),
                (resolve ? "Resolved" : "Replied to") + " ticket " + ticket.number());
        return load(id, null);
    }

    private static MapSqlParameterSource key(UUID tenantId, UUID id, Instant at) {
        return new MapSqlParameterSource("tenantId", tenantId).addValue("id", id).addValue("at", Timestamp.from(at));
    }

    private String myName() {
        return jdbc.queryForList("select full_name from app_user where id = :id",
                new MapSqlParameterSource("id", TenantContext.userId().orElseThrow()), String.class)
                .stream().findFirst().orElse("User");
    }

    private void addMessage(UUID tenantId, UUID ticketId, boolean fromStaff, String author, String body, Instant now) {
        jdbc.update("""
                insert into support_ticket_message (id, tenant_id, ticket_id, from_staff, author_name, body, created_at)
                values (:id, :tenantId, :ticket, :staff, :author, :body, :at)""",
                new MapSqlParameterSource("id", Uuids.v7()).addValue("tenantId", tenantId).addValue("ticket", ticketId)
                        .addValue("staff", fromStaff).addValue("author", author).addValue("body", body.trim())
                        .addValue("at", Timestamp.from(now)));
    }

    /** @param tenantId null only for staff, who see every business. */
    private Thread load(UUID id, UUID tenantId) {
        var params = new MapSqlParameterSource("id", id);
        String where = "where t.id = :id";
        if (tenantId != null) {
            where += " and t.tenant_id = :tenantId";
            params.addValue("tenantId", tenantId);
        }
        Ticket ticket = tickets(where, params).stream().findFirst().orElseThrow(() -> new MarunthagamException(
                HttpStatus.NOT_FOUND, "TENANCY_SUPPORT_NOT_FOUND", "That ticket was not found."));
        List<Message> messages = jdbc.query(
                "select * from support_ticket_message where ticket_id = :id order by created_at, id", params,
                (rs, i) -> new Message(rs.getBoolean("from_staff"), rs.getString("author_name"), rs.getString("body"),
                        rs.getTimestamp("created_at").toInstant()));
        return new Thread(ticket, messages);
    }

    private List<Ticket> tickets(String tail, MapSqlParameterSource params) {
        Instant now = clock.instant();
        return jdbc.query("""
                select t.*, tn.name as business_name
                  from support_ticket t join tenant tn on tn.id = t.tenant_id
                """ + tail, params, (rs, i) -> ticket(rs, now));
    }

    private static Ticket ticket(ResultSet rs, Instant now) throws SQLException {
        Instant respondBy = rs.getTimestamp("respond_by").toInstant();
        Instant resolveBy = rs.getTimestamp("resolve_by").toInstant();
        Instant first = instant(rs, "first_response_at");
        String status = rs.getString("status");
        boolean overdue = !"RESOLVED".equals(status)
                && ((first == null && now.isAfter(respondBy)) || now.isAfter(resolveBy));
        int rating = rs.getInt("rating");
        Integer rated = rs.wasNull() ? null : rating;
        return new Ticket(rs.getObject("id", UUID.class), rs.getLong("number"), rs.getString("business_name"),
                rs.getString("subject"), rs.getString("priority"), status, rs.getTimestamp("created_at").toInstant(),
                respondBy, resolveBy, first, overdue, rs.getTimestamp("escalated_at") != null, rated);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp t = rs.getTimestamp(column);
        return t == null ? null : t.toInstant();
    }
}

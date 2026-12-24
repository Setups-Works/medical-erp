package com.setupsworks.marunthagam.modules.crm.service;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * CRM-07: support tickets for customer issues beyond complaints. A ticket has a number, a contact (a customer or just a
 * name), a category and priority (from the reference tables; the priority sets the time there is to resolve it), an owner,
 * a status and a history of notes and changes. Resolving needs a written resolution; only a resolved ticket can be closed;
 * a resolved or closed one can be reopened. Needs crm.ticket.view to read and crm.ticket.manage to change.
 */
@Service
public class TicketService {

    public static final String VIEW = "crm.ticket.view";
    public static final String MANAGE = "crm.ticket.manage";
    private static final List<String> STATUSES = List.of("OPEN", "IN_PROGRESS", "WAITING", "RESOLVED", "CLOSED");

    @Schema(name = "TicketChoice")
    public record Choice(String code, String label) {
    }

    @Schema(name = "TicketPriority")
    public record Priority(String code, String label, int resolveHours) {
    }

    @Schema(name = "TicketAssignee")
    public record Assignee(UUID id, String name) {
    }

    @Schema(name = "TicketOptions")
    public record Options(List<Choice> categories, List<Priority> priorities, List<String> statuses, List<Assignee> assignees) {
    }

    @Schema(name = "Ticket")
    public record Ticket(UUID id, int number, UUID partyId, String contact, String billNo, String subject, String description, String category, String categoryLabel,
            String priority, String priorityLabel, String status, UUID assigneeId, String assigneeName, Instant dueAt, boolean overdue, String resolution,
            Instant createdAt, String createdBy, long version) {
    }

    @Schema(name = "TicketNote")
    public record Note(UUID id, String kind, String body, String by, Instant at) {
    }

    @Schema(name = "TicketDetail")
    public record Detail(Ticket ticket, List<Note> notes) {
    }

    @Schema(name = "TicketPage")
    public record Page(List<Ticket> items, long open, long overdue, int page, int size, long totalItems, int totalPages) {
    }

    @Schema(name = "TicketCreate")
    public record Create(UUID id, UUID partyId, String contact, String billNo, String subject, String description, String category, String priority, UUID assigneeId) {
    }

    @Schema(name = "TicketChange")
    public record Change(String subject, String description, String category, String priority, String status, UUID assigneeId, String resolution) {
    }

    @Schema(name = "TicketNoteCreate")
    public record AddNote(UUID id, String body) {
    }

    private final JdbcTemplate jdbc;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    TicketService(JdbcTemplate jdbc, PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.jdbc = jdbc;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Options options() {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        return new Options(categories(), priorities(), STATUSES,
                jdbc.query("select id, full_name from app_user where tenant_id = ? and status = 'ACTIVE' order by full_name", (rs, i) -> new Assignee(rs.getObject(1, UUID.class), rs.getString(2)), tenantId));
    }

    private List<Choice> categories() {
        return jdbc.query("select code, label from crm_ticket_category order by sort_order, code", (rs, i) -> new Choice(rs.getString(1), rs.getString(2)));
    }

    private List<Priority> priorities() {
        return jdbc.query("select code, label, resolve_hours from crm_ticket_priority order by sort_order, code", (rs, i) -> new Priority(rs.getString(1), rs.getString(2), rs.getInt(3)));
    }

    private static final String SQL = """
            select t.id, t.number, t.party_id, t.contact, i.doc_no, t.subject, t.description, t.category, c.label, t.priority, p.label, t.status,
                   t.assignee_id, a.full_name, t.due_at, t.resolution, t.created_at, u.full_name, t.version
              from crm_ticket t join crm_ticket_category c on c.code = t.category join crm_ticket_priority p on p.code = t.priority
              left join sales_invoice i on i.id = t.invoice_id left join app_user a on a.id = t.assignee_id left join app_user u on u.id = t.created_by""";

    private Ticket ticket(ResultSet rs) throws SQLException {
        String status = rs.getString(12);
        Instant due = rs.getTimestamp(15).toInstant();
        boolean overdue = !status.equals("RESOLVED") && !status.equals("CLOSED") && due.isBefore(clock.instant());
        return new Ticket(rs.getObject(1, UUID.class), rs.getInt(2), rs.getObject(3, UUID.class), rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8),
                rs.getString(9), rs.getString(10), rs.getString(11), status, rs.getObject(13, UUID.class), rs.getString(14), due, overdue, rs.getString(16),
                rs.getTimestamp(17).toInstant(), rs.getString(18), rs.getLong(19));
    }

    @Transactional(readOnly = true)
    public Page list(String status, String priority, UUID assigneeId, String q, Integer page, Integer size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        if (status != null && !"ACTIVE".equals(status) && !STATUSES.contains(status)) {
            throw invalid("status", "That status is not known.");
        }
        int s = size == null ? 20 : Math.min(Math.max(size, 1), 100);
        int p = Math.max(page == null ? 0 : page, 0);
        StringBuilder where = new StringBuilder(" where t.tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(tenantId));
        if ("ACTIVE".equals(status)) {
            where.append(" and t.status not in ('RESOLVED', 'CLOSED')");
        } else if (status != null) {
            where.append(" and t.status = ?");
            args.add(status);
        }
        if (priority != null) {
            where.append(" and t.priority = ?");
            args.add(priority);
        }
        if (assigneeId != null) {
            where.append(" and t.assignee_id = ?");
            args.add(assigneeId);
        }
        if (q != null && !q.isBlank()) {
            String like = "%" + q.trim().toLowerCase().replace("\\", "").replace("%", "").replace("_", "") + "%";
            where.append(" and (lower(t.subject) like ? or lower(t.contact) like ? or t.number::text = ?)");
            args.add(like);
            args.add(like);
            args.add(q.trim().replace("#", ""));
        }
        long total = jdbc.queryForObject("select count(*) from crm_ticket t" + where, Long.class, args.toArray());
        List<Object> paged = new ArrayList<>(args);
        paged.add(s);
        paged.add((long) p * s);
        List<Ticket> items = jdbc.query(SQL + where + " order by (t.status in ('RESOLVED', 'CLOSED')), t.due_at, t.number desc limit ? offset ?", (rs, i) -> ticket(rs), paged.toArray());
        long open = jdbc.queryForObject("select count(*) from crm_ticket where tenant_id = ? and status not in ('RESOLVED', 'CLOSED')", Long.class, tenantId);
        long overdue = jdbc.queryForObject("select count(*) from crm_ticket where tenant_id = ? and status not in ('RESOLVED', 'CLOSED') and due_at < ?", Long.class, tenantId, Timestamp.from(clock.instant()));
        return new Page(items, open, overdue, p, s, total, (int) ((total + s - 1) / s));
    }

    @Transactional(readOnly = true)
    public Detail get(UUID id) {
        permissions.require(VIEW);
        return detail(TenantContext.requireTenantId(), id);
    }

    private Detail detail(UUID tenantId, UUID id) {
        Ticket t = find(tenantId, id);
        List<Note> notes = jdbc.query("select n.id, n.kind, n.body, u.full_name, n.created_at from crm_ticket_note n left join app_user u on u.id = n.created_by where n.tenant_id = ? and n.ticket_id = ? order by n.created_at, n.id",
                (rs, i) -> new Note(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getTimestamp(5).toInstant()), tenantId, id);
        return new Detail(t, notes);
    }

    private Ticket find(UUID tenantId, UUID id) {
        return jdbc.query(SQL + " where t.tenant_id = ? and t.id = ?", (rs, i) -> ticket(rs), tenantId, id).stream().findFirst()
                .orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "CRM_TICKET_NOT_FOUND", "We couldn’t find that ticket."));
    }

    @Transactional
    public Detail create(Create in) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID by = TenantContext.userId().orElse(null);
        if (in.id() == null) {
            throw invalid("id", "Send a client-made id so a retry doesn't open two.");
        }
        if (!jdbc.queryForList("select id from crm_ticket where tenant_id = ? and id = ?", UUID.class, tenantId, in.id()).isEmpty()) {
            return detail(tenantId, in.id());
        }
        String subject = required("subject", in.subject(), 150, "Give the issue a short subject.");
        String description = required("description", in.description(), 2000, "Describe the issue.");
        category(in.category());
        Priority priority = priority(in.priority());
        String contact = in.contact() == null ? "" : in.contact().trim();
        if (in.partyId() != null) {
            var names = jdbc.queryForList("select name from party where tenant_id = ? and id = ?", String.class, tenantId, in.partyId());
            if (names.isEmpty()) {
                throw invalid("partyId", "Choose one of your customers.");
            }
            contact = names.getFirst();
        }
        contact = required("contact", contact, 120, "Say who has the issue: a customer or a name.");
        UUID invoice = null;
        if (in.billNo() != null && !in.billNo().isBlank()) {
            invoice = jdbc.queryForList("select id from sales_invoice where tenant_id = ? and doc_no = ? order by doc_date desc limit 1", UUID.class, tenantId, in.billNo().trim())
                    .stream().findFirst().orElseThrow(() -> invalid("billNo", "No bill has that number."));
        }
        assignee(tenantId, in.assigneeId());
        Instant now = clock.instant();
        int number = jdbc.queryForObject("insert into crm_ticket_counter (tenant_id, last_number) values (?, 1) on conflict (tenant_id) do update set last_number = crm_ticket_counter.last_number + 1 returning last_number", Integer.class, tenantId);
        jdbc.update("""
                insert into crm_ticket (id, tenant_id, number, party_id, invoice_id, contact, subject, description, category, priority, assignee_id, due_at,
                    created_at, created_by, updated_at, updated_by) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                in.id(), tenantId, number, in.partyId(), invoice, contact, subject, description, in.category(), priority.code(), in.assigneeId(),
                Timestamp.from(now.plus(Duration.ofHours(priority.resolveHours()))), Timestamp.from(now), by, Timestamp.from(now), by);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.CUSTOMER_TICKET, in.id(), "Opened support ticket " + number));
        return detail(tenantId, in.id());
    }

    @Transactional
    public Detail change(UUID id, long version, Change in) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID by = TenantContext.userId().orElse(null);
        Ticket t = find(tenantId, id);
        String status = in.status() == null ? t.status() : in.status();
        if (!STATUSES.contains(status)) {
            throw invalid("status", "That status is not known.");
        }
        if (status.equals("CLOSED") && !t.status().equals("CLOSED") && !t.status().equals("RESOLVED")) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "CRM_TICKET_NOT_RESOLVED", "Resolve the ticket before closing it.").setProperty("field", "status");
        }
        boolean done = status.equals("RESOLVED") || status.equals("CLOSED");
        String resolution = in.resolution() == null || in.resolution().isBlank() ? null : in.resolution().trim();
        if (resolution != null && resolution.length() > 1000) {
            throw invalid("resolution", "Keep the resolution to 1000 characters.");
        }
        if (done && resolution == null) {
            throw invalid("resolution", "Write how it was resolved.");
        }
        String subject = required("subject", in.subject(), 150, "Give the issue a short subject.");
        String description = required("description", in.description(), 2000, "Describe the issue.");
        category(in.category());
        Priority priority = priority(in.priority());
        assignee(tenantId, in.assigneeId());
        // A new priority restarts the clock from when the ticket was opened.
        Instant due = priority.code().equals(t.priority()) ? t.dueAt() : t.createdAt().plus(Duration.ofHours(priority.resolveHours()));
        boolean wasDone = t.status().equals("RESOLVED") || t.status().equals("CLOSED");
        Instant now = clock.instant();
        int rows = jdbc.update("""
                update crm_ticket set subject = ?, description = ?, category = ?, priority = ?, status = ?, assignee_id = ?, due_at = ?, resolution = ?,
                    resolved_at = case when ? then coalesce(resolved_at, ?) else null end, updated_at = ?, updated_by = ?, version = version + 1
                 where tenant_id = ? and id = ? and version = ?""",
                subject, description, in.category(), priority.code(), status, in.assigneeId(), Timestamp.from(due), done ? resolution : null,
                done, Timestamp.from(now), Timestamp.from(now), by, tenantId, id, version);
        if (rows == 0) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
        }
        List<String> changes = new ArrayList<>();
        if (!status.equals(t.status())) {
            changes.add((wasDone && !done ? "Reopened: " : "Status: ") + t.status() + " to " + status);
        }
        if (!priority.code().equals(t.priority())) {
            changes.add("Priority: " + t.priorityLabel() + " to " + priority.label());
        }
        if (!Objects.equals(t.assigneeId(), in.assigneeId())) {
            changes.add(in.assigneeId() == null ? "No one is assigned" : "Assigned to " + jdbc.queryForObject("select full_name from app_user where id = ?", String.class, in.assigneeId()));
        }
        if (done && !Objects.equals(t.resolution(), resolution)) {
            changes.add("Resolution: " + resolution);
        }
        if (!changes.isEmpty()) {
            String body = String.join(". ", changes);
            note(tenantId, UUID.randomUUID(), id, "CHANGE", body.length() > 1000 ? body.substring(0, 1000) : body, by);
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.CUSTOMER_TICKET, id, "Changed support ticket " + t.number() + (status.equals(t.status()) ? "" : " to " + status.toLowerCase(java.util.Locale.ROOT))));
        return detail(tenantId, id);
    }

    @Transactional
    public Detail addNote(UUID id, AddNote in) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Ticket t = find(tenantId, id);
        if (in.id() == null) {
            throw invalid("id", "Send a client-made id so a retry doesn't add it twice.");
        }
        String body = required("body", in.body(), 1000, "Write the note.");
        if (jdbc.queryForList("select id from crm_ticket_note where tenant_id = ? and id = ?", UUID.class, tenantId, in.id()).isEmpty()) {
            note(tenantId, in.id(), id, "NOTE", body, TenantContext.userId().orElse(null));
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.CUSTOMER_TICKET, id, "Added a note to support ticket " + t.number()));
        }
        return detail(tenantId, id);
    }

    private void note(UUID tenantId, UUID noteId, UUID ticket, String kind, String body, UUID by) {
        jdbc.update("insert into crm_ticket_note (id, tenant_id, ticket_id, kind, body, created_at, created_by) values (?, ?, ?, ?, ?, ?, ?)", noteId, tenantId, ticket, kind, body, Timestamp.from(clock.instant()), by);
    }

    private void category(String code) {
        if (code == null || categories().stream().noneMatch(c -> c.code().equals(code))) {
            throw invalid("category", "Choose a category.");
        }
    }

    private Priority priority(String code) {
        return priorities().stream().filter(p -> p.code().equals(code)).findFirst().orElseThrow(() -> invalid("priority", "Choose a priority."));
    }

    private void assignee(UUID tenantId, UUID id) {
        if (id != null && jdbc.queryForObject("select count(*) from app_user where tenant_id = ? and id = ? and status = 'ACTIVE'", Long.class, tenantId, id) == 0) {
            throw invalid("assigneeId", "Choose one of your active people.");
        }
    }

    private static String required(String field, String raw, int max, String message) {
        String v = raw == null ? "" : raw.trim();
        if (v.isEmpty() || v.length() > max) {
            throw invalid(field, v.isEmpty() ? message : "Keep it to " + max + " characters.");
        }
        return v;
    }

    private static MarunthagamException invalid(String field, String message) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, "CRM_TICKET_INVALID", message).setProperty("field", field);
    }
}

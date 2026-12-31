package com.setupsworks.marunthagam.modules.crm.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * ENG-02: customer feedback after purchase. When switched on (off by default) the bill's WhatsApp message carries a private
 * link; the customer rates the visit and may write a comment, once, before the link lapses. Only the hash of the link's
 * token is kept. Staff read it, see the average and follow up. Needs crm.feedback.view to read and crm.feedback.manage to
 * change settings or follow up; the two public calls need only the token.
 */
@Service
@EnableConfigurationProperties(FeedbackProperties.class)
public class FeedbackService {

    public static final String VIEW = "crm.feedback.view";
    public static final String MANAGE = "crm.feedback.manage";
    private static final Pattern TOKEN = Pattern.compile("^[0-9a-f]{32}$");
    private static final int MAX_PAGE = 100;

    @Schema(name = "FeedbackSettings")
    public record Settings(boolean enabled, String template, int linkDays, String question) {
    }

    @Schema(name = "FeedbackRow")
    public record Row(UUID id, UUID invoiceId, String billNo, String customerName, String branchName, int rating, String comment,
            Instant submittedAt, String status, String staffNote, long version) {
    }

    @Schema(name = "FeedbackSummary")
    public record Summary(long sent, long received, String average, List<Long> byRating) {
    }

    @Schema(name = "FeedbackPage")
    public record Page(Summary summary, List<Row> items, int page, int size, long totalItems, int totalPages) {
    }

    @Schema(name = "FeedbackFollowUp")
    public record FollowUp(String status, String staffNote) {
    }

    @Schema(name = "PublicFeedbackForm")
    public record PublicForm(String businessName, String billNo, LocalDate billDate, String question, boolean submitted) {
    }

    @Schema(name = "PublicFeedbackAnswer")
    public record Answer(Integer rating, String comment) {
    }

    private record Invite(UUID id, UUID tenantId, Instant expiresAt, Integer rating, String comment, String business, String billNo,
            LocalDate billDate, String question) {
    }

    private final JdbcTemplate jdbc;
    private final FeedbackProperties properties;
    private final MessageSettingService templates;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;
    private final TransactionTemplate tx;
    private final SecureRandom random = new SecureRandom();

    FeedbackService(JdbcTemplate jdbc, FeedbackProperties properties, MessageSettingService templates,
            PermissionChecker permissions, AuditRecorder audit, Clock clock, PlatformTransactionManager transactions) {
        this.jdbc = jdbc;
        this.properties = properties;
        this.templates = templates;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
        this.tx = new TransactionTemplate(transactions);
    }

    // ---------------------------------------------------------------- settings

    @Transactional(readOnly = true)
    public Settings settings() {
        permissions.require(VIEW);
        return read(TenantContext.requireTenantId());
    }

    private Settings read(UUID tenantId) {
        return jdbc.query("select enabled, template, link_days, question from crm_feedback_setting where tenant_id = ?",
                (rs, i) -> new Settings(rs.getBoolean(1), rs.getString(2), rs.getInt(3), rs.getString(4)), tenantId)
                .stream().findFirst().orElse(new Settings(false, null, 30, "How was your visit?"));
    }

    @Transactional
    public Settings save(Settings in) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        String template = in.template() == null || in.template().isBlank() ? null : in.template().trim();
        String question = in.question() == null ? "" : in.question().trim();
        if (in.linkDays() < 1 || in.linkDays() > 365) {
            throw invalid("linkDays", "The link can stay open for 1 to 365 days.");
        }
        if (question.isEmpty() || question.length() > 200) {
            throw invalid("question", "Write a question of up to 200 characters.");
        }
        if (in.enabled() && template == null) {
            throw invalid("template", "Choose the approved template that carries the feedback link.");
        }
        templates.requireApproved(tenantId, template, "template");
        jdbc.update("""
                insert into crm_feedback_setting (tenant_id, enabled, template, link_days, question, updated_at, updated_by)
                values (?, ?, ?, ?, ?, ?, ?) on conflict (tenant_id) do update set enabled = excluded.enabled,
                    template = excluded.template, link_days = excluded.link_days, question = excluded.question,
                    updated_at = excluded.updated_at, updated_by = excluded.updated_by""",
                tenantId, in.enabled(), template, in.linkDays(), question, Timestamp.from(clock.instant()),
                TenantContext.userId().orElse(null));
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.FEEDBACK_SETTING, tenantId,
                in.enabled() ? "Switched feedback links on" : "Saved feedback settings (links off)"));
        return read(tenantId);
    }

    // ---------------------------------------------------------------- the link

    /** The template and link to send with this bill, or empty when feedback is off. Makes (or renews) the bill's link. */
    java.util.Optional<Link> linkFor(UUID tenantId, UUID invoiceId, UUID partyId) {
        Settings s = read(tenantId);
        if (!s.enabled()) {
            return java.util.Optional.empty();
        }
        byte[] bytes = new byte[16];
        random.nextBytes(bytes);
        String token = HexFormat.of().formatHex(bytes);
        Instant now = clock.instant();
        int rows = jdbc.update("""
                insert into crm_feedback (id, tenant_id, branch_id, invoice_id, party_id, token_hash, created_at, expires_at)
                select ?, tenant_id, branch_id, id, ?, ?, ?, ? from sales_invoice where tenant_id = ? and id = ?
                on conflict (tenant_id, invoice_id) do update set token_hash = excluded.token_hash,
                    expires_at = excluded.expires_at where crm_feedback.submitted_at is null""",
                UUID.randomUUID(), partyId, hash(token), Timestamp.from(now), Timestamp.from(now.plus(Duration.ofDays(s.linkDays()))),
                tenantId, invoiceId);
        return rows == 0 ? java.util.Optional.empty() : java.util.Optional.of(new Link(s.template(), properties.linkBase() + token));
    }

    record Link(String template, String url) {
    }

    // ---------------------------------------------------------------- staff

    @Transactional(readOnly = true)
    public Page list(String status, Integer maxRating, UUID branchId, Integer page, Integer size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        if (status != null && !List.of("NEW", "SEEN", "RESOLVED").contains(status)) {
            throw invalid("status", "Choose new, seen or resolved.");
        }
        if (maxRating != null && (maxRating < 1 || maxRating > 5)) {
            throw invalid("maxRating", "A rating is 1 to 5.");
        }
        int s = size == null ? 20 : Math.min(Math.max(size, 1), MAX_PAGE);
        int p = Math.max(page == null ? 0 : page, 0);
        StringBuilder where = new StringBuilder(" where f.tenant_id = ? and f.submitted_at is not null");
        List<Object> args = new ArrayList<>(List.of(tenantId));
        if (status != null) {
            where.append(" and f.status = ?");
            args.add(status);
        }
        if (maxRating != null) {
            where.append(" and f.rating <= ?");
            args.add(maxRating);
        }
        if (branchId != null) {
            where.append(" and f.branch_id = ?");
            args.add(branchId);
        }
        long total = jdbc.queryForObject("select count(*) from crm_feedback f" + where, Long.class, args.toArray());
        List<Object> paged = new ArrayList<>(args);
        paged.add(s);
        paged.add((long) p * s);
        List<Row> items = jdbc.query(ROW_SQL + where + " order by f.submitted_at desc, f.id limit ? offset ?", (rs, i) -> row(rs), paged.toArray());
        return new Page(summary(tenantId, branchId), items, p, s, total, (int) ((total + s - 1) / s));
    }

    private static final String ROW_SQL = """
            select f.id, f.invoice_id, i.doc_no, coalesce(p.name, ''), b.name, f.rating, f.comment, f.submitted_at, f.status,
                   f.staff_note, f.version
              from crm_feedback f join sales_invoice i on i.id = f.invoice_id
              join party p on p.id = f.party_id join branch b on b.id = f.branch_id""";

    private static Row row(ResultSet rs) throws SQLException {
        return new Row(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getString(5),
                rs.getInt(6), rs.getString(7), rs.getTimestamp(8).toInstant(), rs.getString(9), rs.getString(10), rs.getLong(11));
    }

    private Summary summary(UUID tenantId, UUID branchId) {
        String branch = branchId == null ? "" : " and branch_id = ?";
        Object[] args = branchId == null ? new Object[] { tenantId } : new Object[] { tenantId, branchId };
        return jdbc.queryForObject("""
                select count(*), count(rating), coalesce(to_char(avg(rating), 'FM0.0'), ''),
                       count(*) filter (where rating = 1), count(*) filter (where rating = 2), count(*) filter (where rating = 3),
                       count(*) filter (where rating = 4), count(*) filter (where rating = 5)
                  from crm_feedback where tenant_id = ?""" + branch,
                (rs, i) -> new Summary(rs.getLong(1), rs.getLong(2), rs.getString(3).isEmpty() ? null : rs.getString(3),
                        List.of(rs.getLong(4), rs.getLong(5), rs.getLong(6), rs.getLong(7), rs.getLong(8))),
                args);
    }

    @Transactional
    public Row followUp(UUID id, long version, FollowUp in) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        if (in.status() == null || !List.of("NEW", "SEEN", "RESOLVED").contains(in.status())) {
            throw invalid("status", "Choose new, seen or resolved.");
        }
        String note = in.staffNote() == null || in.staffNote().isBlank() ? null : in.staffNote().trim();
        if (note != null && note.length() > 300) {
            throw invalid("staffNote", "Keep the note to 300 characters.");
        }
        int rows = jdbc.update("""
                update crm_feedback set status = ?, staff_note = ?, handled_by = ?, handled_at = ?, version = version + 1
                 where tenant_id = ? and id = ? and submitted_at is not null and version = ?""",
                in.status(), note, TenantContext.userId().orElse(null), Timestamp.from(clock.instant()), tenantId, id, version);
        if (rows == 0) {
            Long found = jdbc.queryForObject("select count(*) from crm_feedback where tenant_id = ? and id = ? and submitted_at is not null",
                    Long.class, tenantId, id);
            if (found == null || found == 0) {
                throw new MarunthagamException(HttpStatus.NOT_FOUND, "CRM_FEEDBACK_NOT_FOUND", "We couldn’t find that feedback.");
            }
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.CUSTOMER_FEEDBACK, id,
                "Marked feedback " + in.status().toLowerCase(java.util.Locale.ROOT)));
        return jdbc.query(ROW_SQL + " where f.tenant_id = ? and f.id = ?", (rs, i) -> row(rs), tenantId, id).getFirst();
    }

    // ---------------------------------------------------------------- the customer, with only the token

    public PublicForm publicForm(String token) {
        Invite inv = invite(token);
        return new PublicForm(inv.business(), inv.billNo(), inv.billDate(), inv.question(), inv.rating() != null);
    }

    /** Saves the answer once. Sending the same answer again is accepted; a different one is refused. */
    public PublicForm submit(String token, Answer answer) {
        Invite inv = invite(token);
        if (answer == null || answer.rating() == null || answer.rating() < 1 || answer.rating() > 5) {
            throw invalid("rating", "Choose a rating from 1 to 5.");
        }
        String comment = answer.comment() == null || answer.comment().isBlank() ? null : answer.comment().trim();
        if (comment != null && comment.length() > 1000) {
            throw invalid("comment", "Keep the comment to 1000 characters.");
        }
        if (inv.rating() == null) {
            TenantContext.callAs(inv.tenantId(), null, () -> tx.execute(status -> {
                int rows = jdbc.update("update crm_feedback set rating = ?, comment = ?, submitted_at = ?, version = version + 1 where tenant_id = ? and id = ? and submitted_at is null",
                        answer.rating().shortValue(), comment, Timestamp.from(clock.instant()), inv.tenantId(), inv.id());
                if (rows == 1) {
                    // The comment stays out of the audit text: it is the customer's own words.
                    audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.CUSTOMER_FEEDBACK, inv.id(), "A customer sent feedback"));
                }
                return rows;
            }));
        } else if (inv.rating().intValue() != answer.rating() || !java.util.Objects.equals(inv.comment(), comment)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "CRM_FEEDBACK_ALREADY_SENT", "Feedback was already sent for this bill. Thank you.");
        }
        return new PublicForm(inv.business(), inv.billNo(), inv.billDate(), inv.question(), true);
    }

    private Invite invite(String token) {
        if (token == null || !TOKEN.matcher(token).matches()) {
            throw notFound();
        }
        Invite inv = TenantContext.callAsSystem(() -> tx.execute(status -> jdbc.query("""
                select f.id, f.tenant_id, f.expires_at, f.rating, f.comment, t.name, i.doc_no, i.doc_date,
                       coalesce(s.question, 'How was your visit?')
                  from crm_feedback f join tenant t on t.id = f.tenant_id join sales_invoice i on i.id = f.invoice_id
                  left join crm_feedback_setting s on s.tenant_id = f.tenant_id
                 where f.token_hash = ?""",
                (rs, i) -> new Invite(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getTimestamp(3).toInstant(),
                        rs.getObject(4) == null ? null : rs.getInt(4), rs.getString(5), rs.getString(6), rs.getString(7),
                        rs.getDate(8).toLocalDate(), rs.getString(9)),
                hash(token)).stream().findFirst().orElse(null)));
        if (inv == null) {
            throw notFound();
        }
        if (inv.rating() == null && inv.expiresAt().isBefore(clock.instant())) {
            throw new MarunthagamException(HttpStatus.GONE, "CRM_FEEDBACK_LINK_EXPIRED", "This link has closed. Thank you for visiting.");
        }
        return inv;
    }

    private static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "CRM_FEEDBACK_LINK_NOT_FOUND", "This link isn’t valid.");
    }

    private static MarunthagamException invalid(String field, String message) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, "CRM_FEEDBACK_INVALID", message).setProperty("field", field);
    }
}

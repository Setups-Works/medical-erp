package com.setupsworks.marunthagam.modules.crm.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.pricing.api.CustomerSegments;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** CRM-10: rule-based customer groups. All the rules that are filled in must be true. */
@Service
public class SegmentService implements CustomerSegments {

    public static final String VIEW = "crm.segment.view";
    public static final String MANAGE = "crm.segment.manage";
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    @Schema(name = "CustomerSegment")
    public record View(UUID id, String name, int withinDays, Integer minBills, String minSpend, Integer inactiveDays,
            String scheduleCode, boolean active, long version) {
    }

    @Schema(name = "CustomerSegmentList")
    public record Listing(List<View> items) {
    }

    @Schema(name = "CustomerSegmentRequest")
    public record Save(@NotNull UUID id, @NotBlank @Size(max = 100) String name, @Min(1) @Max(3650) int withinDays,
            @Min(1) @Max(10000) Integer minBills, @DecimalMin("0.01") @Schema(type = "string") BigDecimal minSpend,
            @Min(1) @Max(3650) Integer inactiveDays, @Size(max = 50) String scheduleCode, boolean active,
            long version) {
    }

    @Schema(name = "SegmentMember")
    public record Member(UUID id, String name, long bills, String spend, LocalDate lastBill) {
    }

    @Schema(name = "SegmentMemberList")
    public record Members(List<Member> items) {
    }

    private static final RowMapper<View> ROW = (rs, i) -> new View(rs.getObject("id", UUID.class),
            rs.getString("name"), rs.getInt("within_days"), (Integer) rs.getObject("min_bills"),
            rs.getBigDecimal("min_spend") == null ? null
                    : rs.getBigDecimal("min_spend").setScale(2, RoundingMode.HALF_UP).toPlainString(),
            (Integer) rs.getObject("inactive_days"), rs.getString("schedule_code"), rs.getBoolean("is_active"),
            rs.getLong("version"));

    private final JdbcTemplate jdbc;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    SegmentService(JdbcTemplate jdbc, PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.jdbc = jdbc;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Listing list() {
        permissions.require(VIEW);
        return new Listing(jdbc.query("select * from customer_segment where tenant_id = ? order by lower(name)", ROW,
                TenantContext.requireTenantId()));
    }

    @Override
    @Transactional(readOnly = true)
    public List<SegmentRef> all(UUID tenantId) {
        return jdbc.query("select id, name, is_active from customer_segment where tenant_id = ? order by lower(name)",
                (rs, i) -> new SegmentRef(rs.getObject("id", UUID.class), rs.getString("name"), rs.getBoolean("is_active")), tenantId);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean contains(UUID tenantId, UUID segmentId, UUID partyId, LocalDate day) {
        View segment = find(tenantId, segmentId);
        return segment != null && segment.active() && !matching(tenantId, segment, partyId, day).isEmpty();
    }

    private View find(UUID tenantId, UUID id) {
        return jdbc.query("select * from customer_segment where tenant_id = ? and id = ?", ROW, tenantId, id)
                .stream().findFirst().orElse(null);
    }

    /** Version -1 creates (a repeat with the same id is harmless); otherwise it changes that version. */
    @Transactional
    public View save(Save in) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID by = TenantContext.userId().orElse(null);
        String schedule = in.scheduleCode() == null || in.scheduleCode().isBlank() ? null : in.scheduleCode().strip();
        if (in.minBills() == null && in.minSpend() == null && in.inactiveDays() == null && schedule == null) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "CRM_SEGMENT_NO_RULE", "Fill in at least one rule.")
                    .setProperty("field", "minBills");
        }
        Timestamp now = Timestamp.from(clock.instant());
        View before = find(tenantId, in.id());
        if (in.version() < 0 && before != null) {
            return before;
        }
        try {
            if (in.version() < 0) {
                jdbc.update("""
                        insert into customer_segment (id, tenant_id, name, within_days, min_bills, min_spend,
                            inactive_days, schedule_code, is_active, created_at, created_by, updated_at, updated_by)
                        values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                        in.id(), tenantId, in.name().strip(), in.withinDays(), in.minBills(), in.minSpend(),
                        in.inactiveDays(), schedule, in.active(), now, by, now, by);
            } else if (jdbc.update("""
                    update customer_segment set name = ?, within_days = ?, min_bills = ?, min_spend = ?,
                        inactive_days = ?, schedule_code = ?, is_active = ?, updated_at = ?, updated_by = ?,
                        version = version + 1
                     where tenant_id = ? and id = ? and version = ?""",
                    in.name().strip(), in.withinDays(), in.minBills(), in.minSpend(), in.inactiveDays(), schedule,
                    in.active(), now, by, tenantId, in.id(), in.version()) == 0) {
                throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                        "Someone else changed this just now. Try again.");
            }
        } catch (DuplicateKeyException e) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "CRM_SEGMENT_DUPLICATE",
                    "A segment with this name already exists.").setProperty("field", "name");
        }
        audit.record(AuditEvent.of(in.version() < 0 ? AuditAction.CREATE : AuditAction.UPDATE,
                AuditEntity.CUSTOMER_SEGMENT, in.id(), "Saved the customer segment " + in.name().strip()));
        return find(tenantId, in.id());
    }

    /** The customers matching the rules today, biggest spenders first. */
    @Transactional(readOnly = true)
    public Members members(UUID id) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        View segment = find(tenantId, id);
        if (segment == null) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "CRM_SEGMENT_NOT_FOUND", "We couldn’t find that segment.");
        }
        return new Members(matching(tenantId, segment, null, LocalDate.now(clock.withZone(INDIA))));
    }

    /** The customers matching the rules on {@code today}, or only {@code partyId} when it matches. */
    private List<Member> matching(UUID tenantId, View segment, UUID partyId, LocalDate today) {
        LocalDate from = today.minusDays(segment.withinDays());
        List<Object> args = new ArrayList<>(List.of(from, from, from, tenantId));
        if (partyId != null) {
            args.add(partyId);
        }
        StringBuilder having = new StringBuilder();
        if (segment.minBills() != null) {
            having.append(" and count(*) filter (where i.doc_date >= ?) >= ?");
            args.add(from);
            args.add(segment.minBills());
        }
        if (segment.minSpend() != null) {
            having.append(" and coalesce(sum(i.grand_total) filter (where i.doc_date >= ?), 0) >= ?");
            args.add(from);
            args.add(new BigDecimal(segment.minSpend()));
        }
        if (segment.inactiveDays() != null) {
            having.append(" and max(i.doc_date) <= ?");
            args.add(today.minusDays(segment.inactiveDays()));
        }
        if (segment.scheduleCode() != null) {
            // The joining " and " stays outside the text block, which strips leading spaces.
            having.append(" and ").append("""
                     bool_or(i.doc_date >= ? and exists (select 1 from sales_line l
                        join item m on m.id = l.item_id and m.tenant_id = l.tenant_id
                       where l.tenant_id = i.tenant_id and l.invoice_id = i.id and m.schedule = ?))""");
            args.add(from);
            args.add(segment.scheduleCode());
        }
        String where = having.isEmpty() ? "" : " having " + having.substring(5);
        return jdbc.query("""
                select p.id, p.name, count(*) filter (where i.doc_date >= ?) as bills,
                       coalesce(sum(i.grand_total) filter (where i.doc_date >= ?), 0) as spend,
                       max(i.doc_date) as last_bill
                  from sales_invoice i join party p on p.id = i.party_id and p.tenant_id = i.tenant_id
                 where ?::date is not null and i.tenant_id = ? and i.status = 'POSTED' and p.party_type = 'CUSTOMER'""" + (partyId == null ? "" : " and p.id = ?")
                + " group by p.id, p.name" + where + " order by spend desc, p.name limit 500",
                (rs, i) -> new Member(rs.getObject("id", UUID.class), rs.getString("name"), rs.getLong("bills"),
                        rs.getBigDecimal("spend").setScale(2, RoundingMode.HALF_UP).toPlainString(),
                        rs.getObject("last_bill", LocalDate.class)),
                args.toArray());
    }
}

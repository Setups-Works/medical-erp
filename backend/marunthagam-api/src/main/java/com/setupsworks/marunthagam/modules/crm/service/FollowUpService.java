package com.setupsworks.marunthagam.modules.crm.service;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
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
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** CRM-06: staff follow-ups (call a customer, collect a payment). */
@Service
public class FollowUpService {

    public static final String VIEW = "crm.reminder.view";
    public static final String MANAGE = "crm.followup.manage";

    @Schema(name = "FollowUp")
    public record View(UUID id, UUID partyId, String customer, String title, LocalDate dueDate, String assignee,
            boolean done) {
    }

    @Schema(name = "FollowUpList")
    public record Listing(List<View> items) {
    }

    @Schema(name = "FollowUpRequest")
    public record Create(@NotNull UUID id, UUID partyId, @NotBlank @Size(max = 200) String title,
            @NotNull LocalDate dueDate, @Size(max = 100) String assignee) {
    }

    private final JdbcTemplate jdbc;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    FollowUpService(JdbcTemplate jdbc, PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.jdbc = jdbc;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Listing list() {
        permissions.require(VIEW);
        return read(TenantContext.requireTenantId());
    }

    private Listing read(UUID tenantId) {
        return new Listing(jdbc.query("""
                select f.*, p.name from followup_task f
                  left join party p on p.id = f.party_id and p.tenant_id = f.tenant_id
                 where f.tenant_id = ? order by f.done, f.due_date limit 500""",
                (rs, i) -> new View(rs.getObject("id", UUID.class), rs.getObject("party_id", UUID.class),
                        rs.getString("name"), rs.getString("title"), rs.getObject("due_date", LocalDate.class),
                        rs.getString("assignee"), rs.getBoolean("done")),
                tenantId));
    }

    @Transactional
    public Listing add(Create in) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID by = TenantContext.userId().orElse(null);
        if (in.partyId() != null && jdbc.queryForObject(
                "select count(*) from party where tenant_id = ? and id = ? and party_type in ('CUSTOMER', 'RETAILER')",
                Long.class, tenantId, in.partyId()) == 0) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "CRM_CUSTOMER_NOT_FOUND", "We couldn’t find that customer.");
        }
        Timestamp now = Timestamp.from(clock.instant());
        if (jdbc.update("""
                insert into followup_task (id, tenant_id, party_id, title, due_date, assignee, created_at, created_by,
                    updated_at, updated_by)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?) on conflict (id) do nothing""",
                in.id(), tenantId, in.partyId(), in.title().strip(), in.dueDate(),
                in.assignee() == null || in.assignee().isBlank() ? null : in.assignee().strip(), now, by, now, by) > 0) {
            audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.FOLLOW_UP, in.id(), "Added a follow-up"));
        }
        return read(tenantId);
    }

    @Transactional
    public Listing done(UUID id) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Timestamp now = Timestamp.from(clock.instant());
        if (jdbc.update("""
                update followup_task set done = true, done_at = ?, updated_at = ?, updated_by = ?,
                    version = version + 1
                 where tenant_id = ? and id = ? and not done""",
                now, now, TenantContext.userId().orElse(null), tenantId, id) > 0) {
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.FOLLOW_UP, id, "Closed a follow-up"));
        }
        return read(tenantId);
    }
}

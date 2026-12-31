package com.setupsworks.marunthagam.modules.crm.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDate;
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
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** CRM-08: membership plans and members. */
@Service
public class MembershipService {

    public static final String VIEW = "crm.membership.view";
    public static final String MANAGE = "crm.membership.manage";

    @Schema(name = "MembershipPlan")
    public record Plan(UUID id, String name, String fee, int validityDays, String discountPercent,
            boolean freeDelivery, boolean active, long version) {
    }

    @Schema(name = "Membership")
    public record Member(UUID id, UUID partyId, String customer, String planName, String fee, LocalDate startsOn,
            LocalDate endsOn, String status) {
    }

    @Schema(name = "MembershipBook")
    public record Book(List<Plan> plans, List<Member> members) {
    }

    @Schema(name = "MembershipPlanRequest")
    public record SavePlan(@NotNull UUID id, @NotBlank @Size(max = 100) String name,
            @NotNull @DecimalMin("0") @Digits(integer = 10, fraction = 2) @Schema(type = "string") BigDecimal fee,
            @Min(1) @Max(3650) int validityDays,
            @NotNull @DecimalMin("0") @DecimalMax("100") @Schema(type = "string") BigDecimal discountPercent, boolean freeDelivery,
            boolean active, long version) {
    }

    @Schema(name = "MembershipRequest")
    public record Join(@NotNull UUID id, @NotNull UUID partyId, @NotNull UUID planId, @NotNull LocalDate startsOn) {
    }

    private static final RowMapper<Plan> PLAN = (rs, i) -> new Plan(rs.getObject("id", UUID.class),
            rs.getString("name"), money(rs.getBigDecimal("fee")), rs.getInt("validity_days"),
            rs.getBigDecimal("discount_percent").toPlainString(), rs.getBoolean("free_delivery"),
            rs.getBoolean("is_active"), rs.getLong("version"));

    private final JdbcTemplate jdbc;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    MembershipService(JdbcTemplate jdbc, PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.jdbc = jdbc;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Book book() {
        permissions.require(VIEW);
        return read(TenantContext.requireTenantId());
    }

    private Book read(UUID tenantId) {
        return new Book(
                jdbc.query("select * from membership_plan where tenant_id = ? order by lower(name)", PLAN, tenantId),
                jdbc.query("""
                        select m.*, p.name from membership m
                          join party p on p.id = m.party_id and p.tenant_id = m.tenant_id
                         where m.tenant_id = ? order by m.ends_on desc limit 500""",
                        (rs, i) -> new Member(rs.getObject("id", UUID.class), rs.getObject("party_id", UUID.class),
                                rs.getString("name"), rs.getString("plan_name"), money(rs.getBigDecimal("fee")),
                                rs.getObject("starts_on", LocalDate.class), rs.getObject("ends_on", LocalDate.class),
                                rs.getString("status")),
                        tenantId));
    }

    /** Version -1 creates; otherwise it changes that version. */
    @Transactional
    public Book savePlan(SavePlan in) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID by = TenantContext.userId().orElse(null);
        Timestamp now = Timestamp.from(clock.instant());
        if (in.version() < 0 && jdbc.queryForObject(
                "select count(*) from membership_plan where tenant_id = ? and id = ?", Long.class, tenantId,
                in.id()) > 0) {
            return read(tenantId);
        }
        try {
            if (in.version() < 0) {
                jdbc.update("""
                        insert into membership_plan (id, tenant_id, name, fee, validity_days, discount_percent,
                            free_delivery, is_active, created_at, created_by, updated_at, updated_by)
                        values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                        in.id(), tenantId, in.name().strip(), in.fee(), in.validityDays(), in.discountPercent(),
                        in.freeDelivery(), in.active(), now, by, now, by);
            } else if (jdbc.update("""
                    update membership_plan set name = ?, fee = ?, validity_days = ?, discount_percent = ?,
                        free_delivery = ?, is_active = ?, updated_at = ?, updated_by = ?, version = version + 1
                     where tenant_id = ? and id = ? and version = ?""",
                    in.name().strip(), in.fee(), in.validityDays(), in.discountPercent(), in.freeDelivery(),
                    in.active(), now, by, tenantId, in.id(), in.version()) == 0) {
                throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                        "Someone else changed this just now. Try again.");
            }
        } catch (DuplicateKeyException e) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "CRM_PLAN_DUPLICATE", "A plan with this name already exists.")
                    .setProperty("field", "name");
        }
        audit.record(AuditEvent.of(in.version() < 0 ? AuditAction.CREATE : AuditAction.UPDATE,
                AuditEntity.MEMBERSHIP_PLAN, in.id(), "Saved the membership plan " + in.name().strip()));
        return read(tenantId);
    }

    /** One running membership per customer at a time; a renewal starts after the current one ends. */
    @Transactional
    public Book join(Join in) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID by = TenantContext.userId().orElse(null);
        jdbc.query("select pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> null,
                "membership:" + tenantId + ":" + in.partyId());
        if (jdbc.queryForObject("select count(*) from membership where tenant_id = ? and id = ?", Long.class,
                tenantId, in.id()) > 0) {
            return read(tenantId);
        }
        if (jdbc.queryForObject(
                "select count(*) from party where tenant_id = ? and id = ? and party_type = 'CUSTOMER'", Long.class,
                tenantId, in.partyId()) == 0) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "CRM_CUSTOMER_NOT_FOUND", "We couldn’t find that customer.");
        }
        Plan plan = jdbc.query("select * from membership_plan where tenant_id = ? and id = ? and is_active", PLAN,
                tenantId, in.planId()).stream().findFirst()
                .orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "CRM_PLAN_NOT_FOUND",
                        "We couldn’t find that plan."));
        LocalDate ends = in.startsOn().plusDays(plan.validityDays() - 1L);
        if (jdbc.queryForObject("""
                select count(*) from membership where tenant_id = ? and party_id = ? and status = 'ACTIVE'
                   and starts_on <= ? and ends_on >= ?""",
                Long.class, tenantId, in.partyId(), ends, in.startsOn()) > 0) {
            MarunthagamException overlap = new MarunthagamException(HttpStatus.CONFLICT, "CRM_MEMBERSHIP_OVERLAP",
                    "This customer already has a membership in that period.");
            overlap.setProperty("field", "startsOn");
            throw overlap;
        }
        Timestamp now = Timestamp.from(clock.instant());
        jdbc.update("""
                insert into membership (id, tenant_id, party_id, plan_id, plan_name, fee, discount_percent,
                    free_delivery, starts_on, ends_on, created_at, created_by, updated_at, updated_by)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                in.id(), tenantId, in.partyId(), plan.id(), plan.name(), new BigDecimal(plan.fee()),
                new BigDecimal(plan.discountPercent()), plan.freeDelivery(), in.startsOn(), ends, now, by, now, by);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.MEMBERSHIP, in.id(),
                "Added a member to " + plan.name()));
        return read(tenantId);
    }

    @Transactional
    public Book cancel(UUID id) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        if (jdbc.update("""
                update membership set status = 'CANCELLED', updated_at = ?, updated_by = ?, version = version + 1
                 where tenant_id = ? and id = ? and status = 'ACTIVE'""",
                Timestamp.from(clock.instant()), TenantContext.userId().orElse(null), tenantId, id) > 0) {
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.MEMBERSHIP, id, "Cancelled a membership"));
        }
        return read(tenantId);
    }

    private static String money(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}

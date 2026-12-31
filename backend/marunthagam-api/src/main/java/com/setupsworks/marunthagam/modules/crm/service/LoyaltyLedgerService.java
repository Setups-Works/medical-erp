package com.setupsworks.marunthagam.modules.crm.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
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
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** CRM-04: the points ledger. A balance is always the sum of the rows. */
@Service
public class LoyaltyLedgerService {

    @Schema(name = "LoyaltyEntry")
    public record Entry(UUID id, UUID partyId, String customer, String type, int points, String value, String note,
            Instant at) {
    }

    @Schema(name = "LoyaltyLedger")
    public record Ledger(List<Entry> items, Long balance) {
    }

    @Schema(name = "LoyaltyEntryRequest")
    public record Create(@NotNull UUID id, @NotNull UUID partyId, @NotNull String type, int points,
            @Size(max = 200) String note) {
    }

    private final JdbcTemplate jdbc;
    private final LoyaltyProgramService program;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    LoyaltyLedgerService(JdbcTemplate jdbc, LoyaltyProgramService program, PermissionChecker permissions,
            AuditRecorder audit, Clock clock) {
        this.jdbc = jdbc;
        this.program = program;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    /** Whole points only; a part point is not given. */
    static int pointsFor(BigDecimal billTotal, BigDecimal pointsPerHundred) {
        return billTotal.multiply(pointsPerHundred).divide(BigDecimal.valueOf(100), 0, RoundingMode.DOWN)
                .intValueExact();
    }

    @Transactional(readOnly = true)
    public Ledger list(UUID partyId) {
        permissions.require(LoyaltyProgramService.VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        List<Object> args = new ArrayList<>(List.of(tenantId));
        String filter = "";
        if (partyId != null) {
            filter = " and e.party_id = ?";
            args.add(partyId);
        }
        List<Entry> items = jdbc.query("""
                select e.*, p.name from loyalty_entry e join party p on p.id = e.party_id and p.tenant_id = e.tenant_id
                 where e.tenant_id = ?""" + filter + " order by e.created_at desc limit 200",
                (rs, i) -> new Entry(rs.getObject("id", UUID.class), rs.getObject("party_id", UUID.class),
                        rs.getString("name"), rs.getString("entry_type"), rs.getInt("points"),
                        rs.getBigDecimal("value_amount") == null ? null
                                : rs.getBigDecimal("value_amount").setScale(2, RoundingMode.HALF_UP).toPlainString(),
                        rs.getString("note"), rs.getTimestamp("created_at").toInstant()),
                args.toArray());
        return new Ledger(items, partyId == null ? null : balance(tenantId, partyId));
    }

    private long balance(UUID tenantId, UUID partyId) {
        return jdbc.queryForObject(
                "select coalesce(sum(points), 0) from loyalty_entry where tenant_id = ? and party_id = ?", Long.class,
                tenantId, partyId);
    }

    /** A redemption or a correction. The client id makes a repeat harmless. */
    @Transactional
    public Ledger add(Create in) {
        permissions.require(LoyaltyProgramService.VIEW);
        boolean redeem = "REDEEM".equals(in.type());
        if (!redeem) {
            if (!"ADJUST".equals(in.type())) {
                throw bad("CRM_LOYALTY_TYPE", "Choose redeem or adjust.", "type");
            }
            permissions.require(LoyaltyProgramService.MANAGE);
            if (in.note() == null || in.note().isBlank()) {
                throw bad("CRM_LOYALTY_NOTE", "Say why the points are adjusted.", "note");
            }
        }
        if (in.points() == 0 || (redeem && in.points() < 0) || Math.abs((long) in.points()) > 1_000_000) {
            throw bad("CRM_LOYALTY_POINTS", "Enter the number of points.", "points");
        }
        UUID tenantId = TenantContext.requireTenantId();
        // One change at a time for one customer, so two redemptions cannot spend the same points.
        jdbc.query("select pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> null,
                "loyalty:" + tenantId + ":" + in.partyId());
        if (jdbc.queryForObject("select count(*) from loyalty_entry where tenant_id = ? and id = ?", Long.class,
                tenantId, in.id()) > 0) {
            return list(in.partyId());
        }
        if (jdbc.queryForObject(
                "select count(*) from party where tenant_id = ? and id = ? and party_type = 'CUSTOMER'", Long.class,
                tenantId, in.partyId()) == 0) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "CRM_CUSTOMER_NOT_FOUND", "We couldn’t find that customer.");
        }
        var rules = program.read(tenantId);
        int points = redeem ? -in.points() : in.points();
        long after = balance(tenantId, in.partyId()) + points;
        if (redeem) {
            if (!rules.enabled()) {
                throw bad("CRM_LOYALTY_OFF", "The loyalty programme is off.", "points");
            }
            if (in.points() < rules.minRedeemPoints()) {
                throw bad("CRM_LOYALTY_MINIMUM", "Redeem at least " + rules.minRedeemPoints() + " points.", "points");
            }
        }
        if (after < 0) {
            throw bad("CRM_LOYALTY_BALANCE", "The customer does not have that many points.", "points");
        }
        BigDecimal value = redeem ? new BigDecimal(rules.pointValue()).multiply(BigDecimal.valueOf(in.points())) : null;
        UUID by = TenantContext.userId().orElse(null);
        insert(in.id(), tenantId, in.partyId(), in.type(), points, value, null, in.note(), by);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.LOYALTY_ENTRY, in.id(),
                (redeem ? "Redeemed " : "Adjusted ") + Math.abs(points) + " points"));
        return list(in.partyId());
    }

    /** Points for one posted bill; nothing when loyalty is off, the bill has no customer or it was already counted. */
    void earn(UUID tenantId, UUID invoiceId) {
        var rules = program.read(tenantId);
        if (!rules.enabled()) {
            return;
        }
        jdbc.query("""
                select party_id, grand_total from sales_invoice
                 where tenant_id = ? and id = ? and party_id is not null""", rs -> {
            int points = pointsFor(rs.getBigDecimal("grand_total"), new BigDecimal(rules.pointsPerHundred()));
            if (points > 0) {
                Timestamp now = Timestamp.from(clock.instant());
                jdbc.update("""
                        insert into loyalty_entry (id, tenant_id, party_id, entry_type, points, invoice_id,
                            created_at, updated_at)
                        select ?, ?, p.id, 'EARN', ?, ?, ?, ? from party p
                         where p.tenant_id = ? and p.id = ? and p.party_type = 'CUSTOMER'
                        on conflict do nothing""",
                        UUID.randomUUID(), tenantId, points, invoiceId, now, now, tenantId,
                        rs.getObject("party_id", UUID.class));
            }
        }, tenantId, invoiceId);
    }

    private void insert(UUID id, UUID tenantId, UUID partyId, String type, int points, BigDecimal value,
            UUID invoiceId, String note, UUID by) {
        Timestamp now = Timestamp.from(clock.instant());
        jdbc.update("""
                insert into loyalty_entry (id, tenant_id, party_id, entry_type, points, value_amount, invoice_id,
                    note, created_at, created_by, updated_at, updated_by)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                id, tenantId, partyId, type, points, value, invoiceId, note == null ? null : note.strip(), now, by,
                now, by);
    }

    private static MarunthagamException bad(String code, String message, String field) {
        MarunthagamException e = new MarunthagamException(HttpStatus.BAD_REQUEST, code, message);
        e.setProperty("field", field);
        return e;
    }
}

package com.setupsworks.marunthagam.modules.sales.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.sql.Date;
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

/** Scheme claims (WHS-14): the free goods given to retailers, valued at cost, against what was claimed from the manufacturer and received. */
@Service
public class SchemeClaimService {

    public static final String VIEW = "returns.claim.view";
    public static final String MANAGE = "returns.claim.manage";

    @Schema(name = "SchemeGiven")
    public record Given(UUID manufacturerId, String manufacturerName, String freeQty, String value) {
    }

    @Schema(name = "SchemeClaim")
    public record Claim(UUID id, String manufacturerName, LocalDate from, LocalDate to, String claimed, String received, String difference,
            String reference, String status) {
    }

    @Schema(name = "SchemeClaimPage")
    public record Page(LocalDate from, LocalDate to, List<Given> given, List<Claim> claims) {
    }

    @Schema(name = "SchemeClaimRequest")
    public record Input(UUID id, UUID manufacturerId, LocalDate from, LocalDate to, BigDecimal claimed) {
    }

    @Schema(name = "SchemeSettleRequest")
    public record Settle(BigDecimal received, String reference) {
    }

    private final JdbcTemplate jdbc;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;

    SchemeClaimService(JdbcTemplate jdbc, PermissionChecker permissions, AuditRecorder audit) {
        this.jdbc = jdbc;
        this.permissions = permissions;
        this.audit = audit;
    }

    private static MarunthagamException bad(String message) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_SCHEME_CLAIM_INVALID", message);
    }

    @Transactional(readOnly = true)
    public Page page(LocalDate from, LocalDate to) {
        permissions.require(VIEW);
        if (from == null || to == null || from.isAfter(to)) {
            throw bad("Choose a period.");
        }
        UUID tenantId = TenantContext.requireTenantId();
        List<Given> given = jdbc.query("""
                select m.id, m.name, sum(l.free_qty), sum(l.free_qty * coalesce(b.purchase_rate, b.landed_cost, 0))
                  from sales_line l
                  join sales_invoice s on s.id = l.invoice_id and s.tenant_id = l.tenant_id
                  join item i on i.id = l.item_id and i.tenant_id = l.tenant_id
                  join manufacturer m on m.id = i.manufacturer_id and m.tenant_id = i.tenant_id
                  left join batch b on b.id = l.batch_id and b.tenant_id = l.tenant_id
                 where l.tenant_id = ? and s.status = 'POSTED' and s.doc_date between ? and ? and l.free_qty > 0
                 group by m.id, m.name order by lower(m.name)""",
                (rs, n) -> new Given(rs.getObject(1, UUID.class), rs.getString(2), rs.getBigDecimal(3).stripTrailingZeros().toPlainString(),
                        money(rs.getBigDecimal(4))), tenantId, Date.valueOf(from), Date.valueOf(to));
        List<Claim> claims = jdbc.query("""
                select c.id, m.name, c.from_date, c.to_date, c.claimed, c.received, c.reference, c.status from scheme_claim c
                  join manufacturer m on m.id = c.manufacturer_id and m.tenant_id = c.tenant_id
                 where c.tenant_id = ? order by c.to_date desc, c.created_at desc limit 200""",
                (rs, n) -> {
                    BigDecimal claimed = rs.getBigDecimal(5);
                    BigDecimal received = rs.getBigDecimal(6);
                    return new Claim(rs.getObject(1, UUID.class), rs.getString(2), rs.getDate(3).toLocalDate(), rs.getDate(4).toLocalDate(),
                            money(claimed), received == null ? null : money(received), money(claimed.subtract(received == null ? BigDecimal.ZERO : received)),
                            rs.getString(7), rs.getString(8));
                }, tenantId);
        return new Page(from, to, given, claims);
    }

    /** Records a claim. One manufacturer cannot be claimed twice for overlapping days. */
    @Transactional
    public Page add(Input in) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        if (in.id() == null || in.manufacturerId() == null || in.from() == null || in.to() == null || in.from().isAfter(in.to())
                || in.claimed() == null || in.claimed().signum() <= 0) {
            throw bad("Choose the manufacturer, the period and an amount above zero.");
        }
        // Locks the manufacturer so that two claims for it cannot be checked at the same time.
        if (jdbc.queryForList("select id from manufacturer where tenant_id = ? and id = ? for update", tenantId, in.manufacturerId()).isEmpty()) {
            throw bad("We couldn’t find that manufacturer.");
        }
        if (jdbc.queryForObject("select count(*) from scheme_claim where tenant_id = ? and id = ?", Integer.class, tenantId, in.id()) == 0) {
            if (jdbc.queryForObject("select count(*) from scheme_claim where tenant_id = ? and manufacturer_id = ? and from_date <= ? and to_date >= ?",
                    Integer.class, tenantId, in.manufacturerId(), Date.valueOf(in.to()), Date.valueOf(in.from())) > 0) {
                throw bad("A claim already covers part of this period.");
            }
            UUID by = TenantContext.userId().orElse(null);
            jdbc.update("insert into scheme_claim (id, tenant_id, manufacturer_id, from_date, to_date, claimed, created_by, updated_by) values (?, ?, ?, ?, ?, ?, ?, ?)",
                    in.id(), tenantId, in.manufacturerId(), Date.valueOf(in.from()), Date.valueOf(in.to()), in.claimed(), by, by);
            audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.SCHEME_CLAIM, in.id().toString(), "Recorded a scheme claim"));
        }
        return page(in.from(), in.to());
    }

    /** Records what the manufacturer gave. A settled claim is not changed; the difference stays visible. */
    @Transactional
    public Page settle(UUID id, Settle in) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        if (in.received() == null || in.received().signum() < 0 || in.reference() == null || in.reference().isBlank() || in.reference().trim().length() > 60) {
            throw bad("Enter the amount received and the credit note or payment reference.");
        }
        var claim = jdbc.queryForList("select from_date, to_date, status from scheme_claim where tenant_id = ? and id = ? for update", tenantId, id)
                .stream().findFirst().orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "SALES_SCHEME_CLAIM_NOT_FOUND", "We couldn’t find that claim."));
        if ("SUBMITTED".equals(claim.get("status"))) {
            jdbc.update("update scheme_claim set received = ?, reference = ?, status = 'SETTLED', updated_at = now(), updated_by = ?, version = version + 1 where tenant_id = ? and id = ?",
                    in.received(), in.reference().trim(), TenantContext.userId().orElse(null), tenantId, id);
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SCHEME_CLAIM, id.toString(), "Settled a scheme claim"));
        }
        return page(((Date) claim.get("from_date")).toLocalDate(), ((Date) claim.get("to_date")).toLocalDate());
    }

    private static String money(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}

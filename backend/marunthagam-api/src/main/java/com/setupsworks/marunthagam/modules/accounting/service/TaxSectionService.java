package com.setupsworks.marunthagam.modules.accounting.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.accounting.api.Tds;
import com.setupsworks.marunthagam.modules.accounting.repository.VoucherStore;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

/** TDS / TCS section and rate masters and the deductions worked out from them (ACX-06). Rates are the business's entries. */
@Service
public class TaxSectionService {

    @Schema(name = "TaxSection")
    public record Section(UUID id, String kind, String code, String name, String ratePct, String threshold, LocalDate effectiveFrom) {
    }

    @Schema(name = "TaxSectionRequest")
    public record SectionInput(UUID id, String kind, String code, String name, @Schema(type = "string") BigDecimal ratePct, @Schema(type = "string") BigDecimal threshold, LocalDate effectiveFrom) {
    }

    @Schema(name = "TaxDeduction")
    public record Deduction(UUID id, String kind, String code, String ledgerName, LocalDate date, String amount, String tax) {
    }

    @Schema(name = "TaxDeductionRequest")
    public record DeductionInput(UUID id, UUID sectionId, UUID ledgerId, LocalDate date, @Schema(type = "string") BigDecimal amount) {
    }

    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final JdbcTemplate jdbc;
    private final VoucherStore vouchers;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    TaxSectionService(JdbcTemplate jdbc, VoucherStore vouchers, PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.jdbc = jdbc;
        this.vouchers = vouchers;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(INDIA));
    }

    private VoucherStore.Entry entry(UUID tenantId, String code, String side, BigDecimal amount) {
        return new VoucherStore.Entry(vouchers.systemLedger(tenantId, code, TenantContext.userId().orElse(null), clock.instant()), side, amount);
    }

    private void post(UUID tenantId, String type, LocalDate date, UUID sourceId, String narration, List<VoucherStore.Entry> entries) {
        vouchers.insert(tenantId, null, type, date, type, sourceId, narration, entries, TenantContext.userId().orElse(null), clock.instant());
    }

    private static MarunthagamException bad(String message) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, "ACCOUNTING_TAX_INVALID", message);
    }

    private static BigDecimal money(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP);
    }

    @Transactional(readOnly = true)
    public List<Section> sections() {
        permissions.require(BooksService.VIEW);
        return jdbc.query("select * from tax_section where tenant_id = ? order by kind, code, effective_from desc",
                (rs, i) -> new Section(rs.getObject("id", UUID.class), rs.getString("kind"), rs.getString("code"), rs.getString("name"),
                        rs.getBigDecimal("rate_pct").stripTrailingZeros().toPlainString(), money(rs.getBigDecimal("threshold")).toPlainString(),
                        rs.getDate("effective_from").toLocalDate()),
                TenantContext.requireTenantId());
    }

    @Transactional
    public List<Section> addSection(SectionInput in) {
        permissions.require(JournalService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        if (in.id() == null || in.effectiveFrom() == null || in.code() == null || in.code().isBlank() || in.code().trim().length() > 20
                || in.name() == null || in.name().isBlank() || in.name().trim().length() > 120 || !("TDS".equals(in.kind()) || "TCS".equals(in.kind()))
                || in.ratePct() == null || in.ratePct().signum() <= 0 || in.ratePct().compareTo(HUNDRED) > 0
                || in.threshold() == null || in.threshold().signum() < 0) {
            throw bad("Enter the type, code, name, rate, threshold and start date.");
        }
        UUID by = TenantContext.userId().orElse(null);
        int made = jdbc.update("""
                insert into tax_section (id, tenant_id, kind, code, name, rate_pct, threshold, effective_from, created_by, updated_by)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?) on conflict do nothing""", in.id(), tenantId, in.kind(), in.code().trim(), in.name().trim(),
                in.ratePct(), in.threshold(), Date.valueOf(in.effectiveFrom()), by, by);
        if (made == 1) {
            audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.TAX_SECTION, in.id().toString(), "Added " + in.kind() + " section " + in.code().trim()));
        } else if (jdbc.queryForObject("select count(*) from tax_section where tenant_id = ? and id = ?", Integer.class, tenantId, in.id()) == 0) {
            throw bad("That section already has a rate from this date.");
        }
        return sections();
    }

    @Transactional(readOnly = true)
    public List<Deduction> deductions() {
        permissions.require(BooksService.VIEW);
        return jdbc.query("""
                select d.id, s.kind, s.code, l.name, d.deducted_on, d.amount, d.tax from tax_deduction d
                  join tax_section s on s.id = d.section_id and s.tenant_id = d.tenant_id
                  join ledger_account l on l.id = d.ledger_id and l.tenant_id = d.tenant_id
                 where d.tenant_id = ? order by d.deducted_on desc, d.created_at desc limit 200""",
                (rs, i) -> new Deduction(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getDate(5).toLocalDate(),
                        money(rs.getBigDecimal(6)).toPlainString(), money(rs.getBigDecimal(7)).toPlainString()),
                TenantContext.requireTenantId());
    }

    /** Works out the tax above the section's threshold for the April to March year and posts Dr party, Cr TDS / TCS payable. */
    @Transactional
    public List<Deduction> deduct(DeductionInput in) {
        permissions.require(JournalService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        if (in.id() == null || in.sectionId() == null || in.ledgerId() == null || in.date() == null || in.amount() == null
                || in.amount().signum() <= 0 || in.date().isAfter(today())) {
            throw bad("Choose the section, the account, a date up to today and an amount above zero.");
        }
        jdbc.queryForList("select id from tax_section where tenant_id = ? and id = ? for update", tenantId, in.sectionId());
        if (jdbc.queryForObject("select count(*) from tax_deduction where tenant_id = ? and id = ?", Integer.class, tenantId, in.id()) > 0) {
            return deductions();
        }
        var section = jdbc.queryForList("select kind, code, rate_pct, threshold, effective_from from tax_section where tenant_id = ? and id = ?", tenantId, in.sectionId())
                .stream().findFirst().orElseThrow(() -> bad("We couldn’t find that section."));
        LocalDate from = ((Date) section.get("effective_from")).toLocalDate();
        Integer newer = jdbc.queryForObject("select count(*) from tax_section where tenant_id = ? and kind = ? and code = ? and effective_from > ? and effective_from <= ?",
                Integer.class, tenantId, section.get("kind"), section.get("code"), Date.valueOf(from), Date.valueOf(in.date()));
        if (from.isAfter(in.date()) || newer > 0) {
            throw bad("Choose the rate that applies on that date.");
        }
        if (jdbc.queryForObject("select count(*) from ledger_account where tenant_id = ? and id = ?", Integer.class, tenantId, in.ledgerId()) == 0) {
            throw bad("We couldn’t find that account.");
        }
        LocalDate yearStart = LocalDate.of(in.date().getMonthValue() >= 4 ? in.date().getYear() : in.date().getYear() - 1, 4, 1);
        BigDecimal before = jdbc.queryForObject("""
                select coalesce(sum(d.amount), 0) from tax_deduction d join tax_section s on s.id = d.section_id and s.tenant_id = d.tenant_id
                 where d.tenant_id = ? and d.ledger_id = ? and s.kind = ? and s.code = ? and d.deducted_on >= ? and d.deducted_on < ?""",
                BigDecimal.class, tenantId, in.ledgerId(), section.get("kind"), section.get("code"), Date.valueOf(yearStart), Date.valueOf(yearStart.plusYears(1)));
        BigDecimal tax = Tds.compute(before, in.amount(), (BigDecimal) section.get("threshold"), (BigDecimal) section.get("rate_pct")).tds();
        UUID by = TenantContext.userId().orElse(null);
        jdbc.update("insert into tax_deduction (id, tenant_id, section_id, ledger_id, deducted_on, amount, tax, created_by, updated_by) values (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                in.id(), tenantId, in.sectionId(), in.ledgerId(), Date.valueOf(in.date()), in.amount(), tax, by, by);
        String kind = (String) section.get("kind");
        if (tax.signum() > 0) {
            post(tenantId, kind + "_DEDUCTION", in.date(), in.id(), kind + " " + section.get("code"),
                    List.of(new VoucherStore.Entry(in.ledgerId(), "DR", tax), entry(tenantId, kind + "_PAYABLE", "CR", tax)));
        }
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.TAX_DEDUCTION, in.id().toString(), kind + " " + section.get("code") + " deduction"));
        return deductions();
    }
}

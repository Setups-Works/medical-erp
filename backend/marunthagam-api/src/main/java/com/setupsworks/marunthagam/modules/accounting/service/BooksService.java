package com.setupsworks.marunthagam.modules.accounting.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.accounting.repository.BooksQueries;
import com.setupsworks.marunthagam.modules.accounting.repository.BooksQueries.EntryRow;
import com.setupsworks.marunthagam.modules.accounting.repository.BooksQueries.LedgerRow;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reading the books (ACC-03, ACC-06, ACC-08): the chart of accounts with balances, one ledger's entries with a running
 * balance, and the trial balance. A balance is shown as an amount and a side, Dr or Cr, never as a negative number.
 * Adding a ledger of your own is the only write; vouchers come from documents (PurchaseVoucherPoster). Builder's
 * choices, a CA to confirm: opening balances count from the first day, party openings are not in the trial balance
 * until the party ledgers carry them, and a ledger's kind is one of the lookup's five natures (no groups yet, ACX-14).
 */
@Service
public class BooksService {

    public static final String VIEW = "accounting.books.view";
    public static final String MANAGE = "accounting.ledger.manage";

    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");
    private static final Pattern CODE = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9._/-]{0,19}$");
    private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}");

    private final BooksQueries queries;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    BooksService(BooksQueries queries, PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.queries = queries;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    /** {@code amount} is never negative; {@code side} is DR or CR (null when the balance is nil). */
    public record Balance(String amount, String side) {
    }

    public record LedgerView(UUID id, String code, String name, String kind, boolean system, boolean supplier,
            Balance balance, String systemCode) {
    }

    public record LedgerList(LocalDate asOn, List<String> kinds, List<LedgerView> items) {
    }

    public record EntryView(LocalDate date, UUID voucherId, String voucherType, String narration, String sourceType,
            UUID sourceId, String debit, String credit, Balance running) {
    }

    public record LedgerBook(UUID id, String code, String name, String kind, LocalDate from, LocalDate to,
            Balance opening, List<EntryView> entries, Balance closing, boolean truncated) {
    }

    public record VoucherLine(int lineNo, UUID ledgerId, String ledgerCode, String ledgerName, String debit, String credit) {
    }

    /** One voucher with every line, for the drill-down from a ledger entry; sourceType / sourceId name the document that made it. */
    public record VoucherView(UUID id, LocalDate date, String voucherType, String narration, String sourceType, UUID sourceId, UUID branchId, String total, List<VoucherLine> lines) {
    }

    public record TrialRow(UUID id, String code, String name, String kind, String debit, String credit) {
    }

    public record TrialBalance(LocalDate asOn, List<TrialRow> rows, String totalDebit, String totalCredit,
            boolean balanced) {
    }

    @Transactional(readOnly = true)
    public LedgerList ledgers(String kind, String q, LocalDate asOn) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        LocalDate on = asOn == null ? today() : asOn;
        String search = q == null || q.isBlank() ? null : q.trim();
        List<String> kinds = queries.kinds();
        if (kind != null && !kind.isBlank() && !kinds.contains(kind)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "ACCOUNTING_KIND_INVALID", "Choose one of the listed kinds.");
        }
        return new LedgerList(on, kinds, queries.ledgers(tenantId, on, kind == null || kind.isBlank() ? null : kind,
                search).stream().map(l -> new LedgerView(l.id(), l.code(), l.name(), l.kind(), l.systemCode() != null,
                        l.partyId() != null, balance(l.balance()), l.systemCode())).toList());
    }

    @Transactional
    public LedgerView addLedger(String codeText, String nameText, String kind, UUID groupId) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        String name = nameText == null ? "" : nameText.trim().replaceAll("\\s+", " ");
        if (name.isEmpty() || name.length() > 120 || CONTROL.matcher(name).find()) {
            throw bad("ACCOUNTING_LEDGER_NAME_INVALID", "Enter the ledger's name (up to 120 characters).", "name");
        }
        if (kind == null || !queries.kinds().contains(kind)) {
            throw bad("ACCOUNTING_KIND_INVALID", "Choose what kind of ledger this is.", "kind");
        }
        if (groupId != null) {
            String nature = queries.groupNature(tenantId, groupId).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                    "ACCOUNTING_GROUP_NOT_FOUND", "That group does not exist."));
            if (!nature.equals(kind)) {
                throw bad("ACCOUNTING_KIND_INVALID", "A ledger is the same kind as its group.", "kind");
            }
        }
        if (queries.nameTaken(tenantId, name)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "ACCOUNTING_LEDGER_NAME_TAKEN",
                    "There is already a ledger with this name.").setProperty("field", "name");
        }
        String code = codeText == null ? "" : codeText.trim();
        if (code.isEmpty()) {
            long next = queries.ledgerCount(tenantId) + 1;
            code = "L" + String.format("%04d", next);
            while (queries.codeTaken(tenantId, code)) {
                code = "L" + String.format("%04d", ++next);
            }
        } else if (!CODE.matcher(code).matches()) {
            throw bad("ACCOUNTING_LEDGER_CODE_INVALID", "Use letters, digits and . _ / - only (up to 20).", "code");
        } else if (queries.codeTaken(tenantId, code)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "ACCOUNTING_LEDGER_CODE_TAKEN",
                    "There is already a ledger with this code.").setProperty("field", "code");
        }
        UUID id = Uuids.v7();
        queries.insertLedger(tenantId, id, code, name, kind, groupId, TenantContext.userId().orElse(null), clock.instant());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.LEDGER, id, "Added ledger " + name)
                .after(Map.of("code", code, "kind", kind)));
        return queries.ledger(tenantId, id, today()).map(l -> new LedgerView(l.id(), l.code(), l.name(), l.kind(),
                false, false, balance(l.balance()), null)).orElseThrow();
    }

    @Transactional(readOnly = true)
    public LedgerBook book(UUID ledgerId, LocalDate from, LocalDate to) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        LocalDate end = to == null ? today() : to;
        LocalDate start = from == null ? end.withDayOfMonth(1) : from;
        if (start.isAfter(end)) {
            throw bad("ACCOUNTING_RANGE_INVALID", "The From date must be on or before the To date.", "from");
        }
        if (start.plusDays(3660).isBefore(end)) {
            throw bad("ACCOUNTING_RANGE_INVALID", "Choose a period of up to ten years.", "to");
        }
        LedgerRow ledger = queries.ledger(tenantId, ledgerId, end).orElseThrow(() -> new MarunthagamException(
                HttpStatus.NOT_FOUND, "ACCOUNTING_LEDGER_NOT_FOUND", "This ledger doesn't exist."));
        BigDecimal running = queries.balanceBefore(tenantId, ledgerId, start);
        Balance opening = balance(running);
        List<EntryRow> rows = queries.entries(tenantId, ledgerId, start, end);
        List<EntryView> out = new ArrayList<>();
        for (EntryRow r : rows) {
            running = "DR".equals(r.side()) ? running.add(r.amount()) : running.subtract(r.amount());
            out.add(new EntryView(r.date(), r.voucherId(), r.voucherType(), r.narration(), r.sourceType(),
                    r.sourceId(), "DR".equals(r.side()) ? money(r.amount()) : null,
                    "CR".equals(r.side()) ? money(r.amount()) : null, balance(running)));
        }
        return new LedgerBook(ledger.id(), ledger.code(), ledger.name(), ledger.kind(), start, end, opening, out,
                balance(running), rows.size() >= 2000);
    }

    @Transactional(readOnly = true)
    public VoucherView voucher(UUID id) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        var v = queries.voucher(tenantId, id).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "ACCOUNTING_VOUCHER_NOT_FOUND", "This voucher doesn't exist."));
        List<VoucherLine> lines = queries.voucherLines(tenantId, id).stream()
                .map(l -> new VoucherLine(l.lineNo(), l.ledgerId(), l.ledgerCode(), l.ledgerName(), "DR".equals(l.side()) ? money(l.amount()) : null, "CR".equals(l.side()) ? money(l.amount()) : null)).toList();
        return new VoucherView(v.id(), v.date(), v.voucherType(), v.narration(), v.sourceType(), v.sourceId(), v.branchId(), money(v.total()), lines);
    }

    @Transactional(readOnly = true)
    public TrialBalance trialBalance(LocalDate asOn) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        LocalDate on = asOn == null ? today() : asOn;
        BigDecimal totalDr = BigDecimal.ZERO;
        BigDecimal totalCr = BigDecimal.ZERO;
        List<TrialRow> rows = new ArrayList<>();
        for (LedgerRow l : queries.ledgers(tenantId, on, null, null)) {
            BigDecimal b = l.balance();
            if (b.signum() == 0 && l.debit().signum() == 0 && l.credit().signum() == 0) {
                continue; // a ledger nothing has touched stays off the trial balance
            }
            BigDecimal dr = b.signum() > 0 ? b : BigDecimal.ZERO;
            BigDecimal cr = b.signum() < 0 ? b.negate() : BigDecimal.ZERO;
            totalDr = totalDr.add(dr);
            totalCr = totalCr.add(cr);
            rows.add(new TrialRow(l.id(), l.code(), l.name(), l.kind(), dr.signum() == 0 ? null : money(dr),
                    cr.signum() == 0 ? null : money(cr)));
        }
        return new TrialBalance(on, rows, money(totalDr), money(totalCr), totalDr.compareTo(totalCr) == 0);
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(ZONE));
    }

    private static Balance balance(BigDecimal signed) {
        return signed.signum() == 0 ? new Balance("0.00", null)
                : new Balance(money(signed.abs()), signed.signum() > 0 ? "DR" : "CR");
    }

    private static String money(BigDecimal v) {
        return v.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString();
    }

    private static MarunthagamException bad(String code, String message, String field) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, code, message).setProperty("field", field);
    }
}

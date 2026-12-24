package com.setupsworks.marunthagam.modules.party.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditHistory;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.party.repository.CreditStore;
import com.setupsworks.marunthagam.modules.party.repository.CreditStore.Customer;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * A customer's credit limit and credit days (PTY-07): the change path with a reason, and the history of changes. The
 * values themselves are {@code party.credit_limit} / {@code party.credit_days} (set when the customer was added); this
 * only adds the audited, version-guarded edit. Rules (mine, Prakalya to confirm): a reason of 3 to 200 characters is
 * needed for every change, raising or lowering; an empty limit removes the limit (no limit = nothing is checked at
 * billing); limit 0 to the configured maximum with up to 2 decimals; days 0 to 365 (configured); a save that changes
 * nothing is a no-op (no new version, no audit entry); a customer merged into another can't be changed. A supplier,
 * a doctor, an unknown id and another business's id are all 404.
 */
@Service
public class CreditTermsService {

    /** Setting the limit and the days. */
    public static final String MANAGE = "party.credit.manage";
    /** Seeing the credit list, its history and overrides: the same permission as the outstanding views. */
    public static final String VIEW = "party.outstanding.view";

    private static final Pattern MONEY = Pattern.compile("^\\d{1,12}(\\.\\d{1,2})?$");
    private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}");
    private static final int HISTORY_MAX = 50;

    private final CreditStore store;
    private final CreditProperties properties;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final AuditHistory history;
    private final Clock clock;

    CreditTermsService(CreditStore store, CreditProperties properties, PermissionChecker permissions,
            AuditRecorder audit, AuditHistory history, Clock clock) {
        this.store = store;
        this.properties = properties;
        this.permissions = permissions;
        this.audit = audit;
        this.history = history;
        this.clock = clock;
    }

    @Schema(name = "CreditTerms")
    public record CreditTerms(UUID customerId, String name, String creditLimit, Integer creditDays, long version,
            Integer maxOpenBills, Integer maxBillAgeDays) {
    }

    /**
     * One line of the history. {@code kind} is TERMS_CHANGED, OVERRIDE_GRANTED, OVERRIDE_REVOKED or OVERRIDE_USED;
     * the limit / days columns fill for TERMS_CHANGED, {@code amount} for the override kinds.
     */
    @Schema(name = "CreditHistoryEntry")
    public record HistoryEntry(UUID id, Instant at, String by, String kind, String summary, String oldLimit,
            String newLimit, Integer oldDays, Integer newDays, String amount, String reason, Integer oldMaxOpenBills,
            Integer newMaxOpenBills, Integer oldMaxBillAgeDays, Integer newMaxBillAgeDays) {
    }

    @Transactional
    public CreditTerms setTerms(UUID customerId, String limitText, Integer days, Integer maxOpenBills,
            Integer maxBillAgeDays, String reasonText, long version) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Customer before = load(tenantId, customerId);
        if (before.merged()) {
            throw PartyMergeService.merged();
        }
        BigDecimal limit = limit(limitText);
        if (days != null && (days < 0 || days > properties.maxDays())) {
            throw bad("PARTY_CREDIT_DAYS_INVALID", "Enter credit days from 0 to " + properties.maxDays() + ".");
        }
        if (maxOpenBills != null && (maxOpenBills < 1 || maxOpenBills > 1000)) {
            throw bad("PARTY_CREDIT_OPEN_BILLS_INVALID", "Enter the most open bills from 1 to 1000, or leave it empty.");
        }
        if (maxBillAgeDays != null && (maxBillAgeDays < 1 || maxBillAgeDays > 3660)) {
            throw bad("PARTY_CREDIT_BILL_AGE_INVALID", "Enter the oldest bill age from 1 to 3660 days, or leave it empty.");
        }
        String reason = reason(reasonText);
        boolean same = same(before.creditLimit(), limit) && java.util.Objects.equals(before.creditDays(), days)
                && java.util.Objects.equals(before.maxOpenBills(), maxOpenBills)
                && java.util.Objects.equals(before.maxBillAgeDays(), maxBillAgeDays);
        if (same) {
            // Nothing to change: no new version, no audit entry (but a stale version is still a conflict).
            if (before.version() != version) {
                throw CustomerGroupService.conflict();
            }
            return view(before);
        }
        if (!store.setTerms(tenantId, customerId, limit, days, maxOpenBills, maxBillAgeDays, version, TenantContext.userId().orElse(null),
                clock.instant())) {
            throw CustomerGroupService.conflict();
        }
        Customer after = load(tenantId, customerId);
        Map<String, Object> was = terms(before);
        Map<String, Object> now = terms(after);
        now.put("kind", "TERMS_CHANGED");
        now.put("reason", reason);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.CUSTOMER_CREDIT, customerId,
                "Changed the credit terms of " + after.name()).before(was).after(now));
        return view(after);
    }

    /** The newest changes of this customer's credit terms and overrides, newest first. */
    @Transactional(readOnly = true)
    public List<HistoryEntry> history(UUID customerId) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        load(tenantId, customerId);
        return history.recent(AuditEntity.CUSTOMER_CREDIT, customerId, HISTORY_MAX).stream().map(e -> {
            Map<String, Object> was = e.before() == null ? Map.of() : e.before();
            Map<String, Object> now = e.after() == null ? Map.of() : e.after();
            String kind = now.get("kind") == null ? "TERMS_CHANGED" : String.valueOf(now.get("kind"));
            return new HistoryEntry(e.id(), e.at(), e.userName(), kind, e.summary(), text(was.get("creditLimit")),
                    text(now.get("creditLimit")), days(was.get("creditDays")), days(now.get("creditDays")),
                    text(now.get("amount")), text(now.get("reason")), days(was.get("maxOpenBills")),
                    days(now.get("maxOpenBills")), days(was.get("maxBillAgeDays")), days(now.get("maxBillAgeDays")));
        }).toList();
    }

    // ---------------------------------------------------------------- rules

    BigDecimal limit(String text) {
        String raw = text == null ? "" : text.trim();
        if (raw.isEmpty()) {
            return null;
        }
        if (!MONEY.matcher(raw).matches() || new BigDecimal(raw).compareTo(properties.maxLimit()) > 0) {
            throw bad("PARTY_CREDIT_LIMIT_INVALID", "Enter a credit limit from 0 to " + properties.maxLimit()
                    .setScale(2, RoundingMode.HALF_UP).toPlainString() + ", with up to 2 decimals, or leave it empty.");
        }
        return new BigDecimal(raw);
    }

    static String reason(String text) {
        String r = text == null ? "" : text.trim();
        if (r.length() < 3 || r.length() > 200 || CONTROL.matcher(r).find()) {
            throw bad("PARTY_CREDIT_REASON_INVALID", "Give a reason of 3 to 200 characters.");
        }
        return r;
    }

    private static boolean same(BigDecimal a, BigDecimal b) {
        return a == null ? b == null : b != null && a.compareTo(b) == 0;
    }

    private Customer load(UUID tenantId, UUID customerId) {
        return store.customer(tenantId, customerId).orElseThrow(CreditTermsService::notFound);
    }

    static MarunthagamException notFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "PARTY_CUSTOMER_NOT_FOUND", "This customer doesn't exist.");
    }

    static MarunthagamException bad(String code, String message) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, code, message);
    }

    private static CreditTerms view(Customer c) {
        return new CreditTerms(c.id(), c.name(), text(c.creditLimit()), c.creditDays(), c.version(), c.maxOpenBills(),
                c.maxBillAgeDays());
    }

    private static Map<String, Object> terms(Customer c) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("creditLimit", text(c.creditLimit()));
        m.put("creditDays", c.creditDays());
        m.put("maxOpenBills", c.maxOpenBills());
        m.put("maxBillAgeDays", c.maxBillAgeDays());
        return m;
    }

    static String text(BigDecimal v) {
        return v == null ? null : v.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static String text(Object v) {
        return v == null ? null : String.valueOf(v);
    }

    private static Integer days(Object v) {
        return v instanceof Number n ? Integer.valueOf(n.intValue()) : null;
    }
}

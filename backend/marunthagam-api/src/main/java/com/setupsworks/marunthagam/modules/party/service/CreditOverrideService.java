package com.setupsworks.marunthagam.modules.party.service;

import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.modules.party.api.CustomerDues;
import com.setupsworks.marunthagam.common.money.CreditRules;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditPeople;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.party.api.CreditGate;
import com.setupsworks.marunthagam.modules.party.repository.CreditStore;
import com.setupsworks.marunthagam.modules.party.repository.CreditStore.Customer;
import com.setupsworks.marunthagam.modules.party.repository.CreditStore.OverrideRow;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Credit overrides (PTY-07 "override approval"): a manager lets ONE bill of up to {@code amount} rupees go above a
 * customer's credit limit (own, else the customer group's) until {@code validUntil}. Rules (mine, Prakalya to confirm): needs {@code
 * credit.override.grant} (OWNER, ACCOUNTANT); the customer must have a limit; one live override per customer (revoke it
 * first to grant another); the window is at most {@code meno.credit.override-max-hours} ahead of the database clock;
 * the bill that uses it uses it up whole (single use); expiry is read off the database clock, never the browser's; it
 * lifts the credit-limit rule only. Also the {@link CreditGate} the sales posting calls. Every grant, revoke and use is
 * audited under the customer's credit history.
 */
@Service
public class CreditOverrideService implements CreditGate {

    public static final String GRANT = "credit.override.grant";

    private static final Pattern MONEY = Pattern.compile("^\\d{1,12}(\\.\\d{1,2})?$");

    private final CreditStore store;
    private final CreditProperties properties;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final AuditPeople people;
    private final Clock clock;
    private final CustomerDues dues;
    private final SettingsFacade settings;

    CreditOverrideService(CreditStore store, CreditProperties properties, PermissionChecker permissions,
            AuditRecorder audit, AuditPeople people, Clock clock,
            CustomerDues dues, SettingsFacade settings) {
        this.dues = dues;
        this.settings = settings;
        this.store = store;
        this.properties = properties;
        this.permissions = permissions;
        this.audit = audit;
        this.people = people;
        this.clock = clock;
    }

    /** {@code status}: ACTIVE (can still be used now), USED, REVOKED or EXPIRED. Money is a decimal string. */
    @Schema(name = "CreditOverride")
    public record OverrideView(UUID id, String amount, Instant validUntil, String reason, String status,
            String grantedBy, Instant grantedAt, String revokedBy, Instant revokedAt, Instant usedAt,
            UUID usedDocumentId, String usedAmount) {
    }

    @Transactional
    public OverrideView grant(UUID customerId, String amountText, Instant validUntil, String reasonText) {
        permissions.require(GRANT);
        UUID tenantId = TenantContext.requireTenantId();
        Customer customer = store.customer(tenantId, customerId).orElseThrow(CreditTermsService::notFound);
        if (customer.merged()) {
            throw PartyMergeService.merged();
        }
        // Credit days alone stop nothing unless the business blocks on overdue bills.
        if (customer.effective().limit() == null && customer.maxOpenBills() == null
                && customer.maxBillAgeDays() == null && !blocksOnOverdue(customer)) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "PARTY_CREDIT_NO_LIMIT",
                    "This customer has no credit rule, so there is nothing to override.");
        }
        BigDecimal amount = amount(amountText);
        String reason = CreditTermsService.reason(reasonText);
        Instant now = store.databaseNow();
        if (validUntil == null || !validUntil.isAfter(now)
                || validUntil.isAfter(now.plus(properties.overrideMaxHours(), ChronoUnit.HOURS))) {
            throw CreditTermsService.bad("PARTY_CREDIT_OVERRIDE_UNTIL_INVALID",
                    "Choose a time in the future, at most " + properties.overrideMaxHours() + " hours from now.");
        }
        UUID by = TenantContext.userId().orElse(null);
        store.expireStale(tenantId, customerId, by, now);
        UUID id = CreditStore.newId();
        if (!store.insertOverride(tenantId, id, customerId, amount, validUntil, reason, by, now)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PARTY_CREDIT_OVERRIDE_EXISTS",
                    "This customer already has an override in force. Revoke it before granting another.");
        }
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("kind", "OVERRIDE_GRANTED");
        after.put("amount", CreditTermsService.text(amount));
        after.put("validUntil", validUntil.toString());
        after.put("reason", reason);
        audit.record(AuditEvent.of(AuditAction.GRANT, AuditEntity.CUSTOMER_CREDIT, customerId,
                "Allowed one bill above the credit limit of " + customer.name()).after(after));
        return view(store.override(tenantId, customerId, id).orElseThrow(), names(tenantId));
    }

    @Transactional
    public OverrideView revoke(UUID customerId, UUID overrideId) {
        permissions.require(GRANT);
        UUID tenantId = TenantContext.requireTenantId();
        Customer customer = store.customer(tenantId, customerId).orElseThrow(CreditTermsService::notFound);
        OverrideRow existing = store.override(tenantId, customerId, overrideId).orElseThrow(() -> new MarunthagamException(
                HttpStatus.NOT_FOUND, "PARTY_CREDIT_OVERRIDE_NOT_FOUND", "This override doesn't exist."));
        if (!store.revoke(tenantId, customerId, overrideId, TenantContext.userId().orElse(null), clock.instant())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PARTY_CREDIT_OVERRIDE_NOT_ACTIVE",
                    "This override is already used, revoked or expired.");
        }
        Map<String, Object> before = new LinkedHashMap<>();
        before.put("amount", CreditTermsService.text(existing.amount()));
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("kind", "OVERRIDE_REVOKED");
        after.put("amount", CreditTermsService.text(existing.amount()));
        after.put("reason", existing.reason());
        audit.record(AuditEvent.of(AuditAction.REVOKE, AuditEntity.CUSTOMER_CREDIT, customerId,
                "Took back the credit override of " + customer.name()).before(before).after(after));
        return view(store.override(tenantId, customerId, overrideId).orElseThrow(), names(tenantId));
    }

    /** Newest first, including used, revoked and expired ones. */
    @Transactional(readOnly = true)
    public List<OverrideView> list(UUID customerId) {
        permissions.require(CreditTermsService.VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        store.customer(tenantId, customerId).orElseThrow(CreditTermsService::notFound);
        Map<UUID, String> names = names(tenantId);
        return store.overrides(tenantId, customerId).stream().map(o -> view(o, names)).toList();
    }

    // ---------------------------------------------------------------- CreditGate (the sales posting)

    @Override
    @Transactional
    public Decision enforce(UUID tenantId, UUID customerId, BigDecimal outstanding, BigDecimal unposted,
            BigDecimal bill, UUID documentId) {
        Customer customer = store.customer(tenantId, customerId).orElse(null);
        // PTY-12: the customer's own limit, else their group's.
        BigDecimal limit = customer == null ? null : customer.effective().limit();
        BigDecimal exposure = outstanding.add(unposted).add(bill);
        BigDecimal shown = limit == null ? null : scale(limit);
        if (customer == null || bill.signum() == 0) {
            return new Decision(true, false, scale(exposure), shown, List.of());
        }
        List<CreditRules.Breach> broken = breaches(tenantId, customer, exposure);
        if (broken.isEmpty()) {
            return new Decision(true, false, scale(exposure), shown, broken);
        }
        Optional<OverrideRow> used = store.consume(tenantId, customerId, bill, documentId,
                TenantContext.userId().orElse(null), clock.instant());
        if (used.isEmpty()) {
            return new Decision(false, false, scale(exposure), shown, broken);
        }
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("kind", "OVERRIDE_USED");
        after.put("amount", CreditTermsService.text(used.get().amount()));
        after.put("billValue", CreditTermsService.text(bill));
        after.put("documentId", documentId == null ? null : documentId.toString());
        after.put("reason", used.get().reason());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.CUSTOMER_CREDIT, customerId,
                "A bill went past the credit rules of " + customer.name() + " on an override").after(after));
        return new Decision(true, true, scale(exposure), shown, broken);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<ActiveOverride> activeOverride(UUID tenantId, UUID customerId) {
        return Optional.ofNullable(store.live(tenantId, List.of(customerId)).get(customerId))
                .map(o -> new ActiveOverride(o.id(), o.amount(), o.validUntil(), o.reason()));
    }

    /** Where a customer stands against their credit rules, for the billing screens. */
    @Schema(name = "CreditStanding")
    public record Standing(String outstanding, String overdue, String creditLimit, Integer creditDays, int openBills,
            Integer maxOpenBills, Long oldestBillDays, Integer maxBillAgeDays, Integer averagePaymentDays,
            List<String> warnings, String overrideAmount, Instant overrideUntil) {
    }

    @Transactional(readOnly = true)
    public Standing standing(UUID customerId) {
        if (!permissions.has(CreditTermsService.VIEW) && !permissions.has("sales.order.manage")
                && !permissions.has("sales.invoice.create")) {
            permissions.require(CreditTermsService.VIEW);
        }
        UUID tenantId = TenantContext.requireTenantId();
        Customer c = store.customer(tenantId, customerId).orElseThrow(CreditTermsService::notFound);
        CustomerDues.Dues d = dues.of(tenantId, customerId);
        var terms = c.effective();
        List<String> warnings = CreditRules.breaches(terms.limit(), d.outstanding(), blocksOnOverdue(c),
                d.overdue(), c.maxOpenBills(), d.openBills(), c.maxBillAgeDays(), d.oldestBillDays()).stream()
                .map(b -> "Customer is " + b.words() + ".").toList();
        OverrideRow live = store.live(tenantId, List.of(customerId)).get(customerId);
        return new Standing(CreditTermsService.text(d.outstanding()), CreditTermsService.text(d.overdue()),
                CreditTermsService.text(terms.limit()), terms.days(), d.openBills(), c.maxOpenBills(),
                d.oldestBillDays(), c.maxBillAgeDays(), d.averagePaymentDays(), warnings,
                live == null ? null : CreditTermsService.text(live.amount()), live == null ? null : live.validUntil());
    }

    private boolean blocksOnOverdue(Customer c) {
        return c.effective().days() != null && settings.flag("credit.block_on_overdue");
    }

    /** The dues are only read when a rule beyond the value limit applies. */
    private List<CreditRules.Breach> breaches(UUID tenantId, Customer c, BigDecimal exposure) {
        boolean overdue = blocksOnOverdue(c);
        CustomerDues.Dues d = overdue || c.maxOpenBills() != null || c.maxBillAgeDays() != null
                ? dues.of(tenantId, c.id()) : null;
        return CreditRules.breaches(c.effective().limit(), exposure, overdue,
                d == null ? BigDecimal.ZERO : d.overdue(), c.maxOpenBills(), d == null ? 0 : d.openBills(),
                c.maxBillAgeDays(), d == null ? null : d.oldestBillDays());
    }

    // ---------------------------------------------------------------- helpers

    private BigDecimal amount(String text) {
        String raw = text == null ? "" : text.trim();
        if (!MONEY.matcher(raw).matches() || new BigDecimal(raw).signum() <= 0
                || new BigDecimal(raw).compareTo(properties.maxLimit()) > 0) {
            throw CreditTermsService.bad("PARTY_CREDIT_OVERRIDE_AMOUNT_INVALID",
                    "Enter the bill value you allow, above 0, with up to 2 decimals.");
        }
        return new BigDecimal(raw);
    }

    private Map<UUID, String> names(UUID tenantId) {
        return people.names(tenantId);
    }

    private static OverrideView view(OverrideRow o, Map<UUID, String> names) {
        return new OverrideView(o.id(), CreditTermsService.text(o.amount()), o.validUntil(), o.reason(),
                o.effectiveStatus(), names.get(o.grantedBy()), o.grantedAt(),
                o.revokedBy() == null ? null : names.get(o.revokedBy()), o.revokedAt(), o.usedAt(),
                o.usedDocumentId(), CreditTermsService.text(o.usedAmount()));
    }

    private static BigDecimal scale(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP);
    }
}

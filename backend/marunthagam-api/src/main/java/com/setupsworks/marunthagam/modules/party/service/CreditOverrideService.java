package com.setupsworks.marunthagam.modules.party.service;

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

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.money.CreditRules;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditPeople;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.party.api.CreditGate;
import com.setupsworks.marunthagam.modules.party.api.CustomerDues;
import com.setupsworks.marunthagam.modules.party.domain.CreditOverride;
import com.setupsworks.marunthagam.modules.party.domain.Party;
import com.setupsworks.marunthagam.modules.party.dto.response.CreditOverrideResponse;
import com.setupsworks.marunthagam.modules.party.dto.response.CreditStandingResponse;
import com.setupsworks.marunthagam.modules.party.mapper.CreditMapper;
import com.setupsworks.marunthagam.modules.party.mapper.TwoDecimals;
import com.setupsworks.marunthagam.modules.party.repository.CreditOverrideRepository;
import com.setupsworks.marunthagam.modules.party.repository.PartyRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DataIntegrityViolationException;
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

    private static final Pattern MONEY = Pattern.compile("^\\d{1,12}(\\.\\d{1,2})?$");

    private final PartyRepository parties;
    private final CreditOverrideRepository overrides;
    private final CreditMapper mapper;
    private final CreditProperties properties;
    private final AuditRecorder audit;
    private final AuditPeople people;
    private final Clock clock;
    private final CustomerDues dues;
    private final SettingsFacade settings;

    CreditOverrideService(PartyRepository parties, CreditOverrideRepository overrides, CreditMapper mapper,
            CreditProperties properties, AuditRecorder audit, AuditPeople people, Clock clock, CustomerDues dues,
            SettingsFacade settings) {
        this.parties = parties;
        this.overrides = overrides;
        this.mapper = mapper;
        this.properties = properties;
        this.audit = audit;
        this.people = people;
        this.clock = clock;
        this.dues = dues;
        this.settings = settings;
    }

    /** The caller has checked {@code credit.override.grant}. */
    @Transactional
    public CreditOverrideResponse grant(UUID customerId, String amountText, Instant validUntil, String reasonText) {
        UUID tenantId = TenantContext.requireTenantId();
        Party customer = customer(tenantId, customerId);
        if (customer.isMerged()) {
            throw PartyErrors.merged();
        }
        // Credit days alone stop nothing unless the business blocks on overdue bills.
        if (customer.effectiveCredit().limit() == null && customer.getCreditMaxOpenBills() == null
                && customer.getCreditMaxBillAgeDays() == null && !blocksOnOverdue(customer)) {
            throw PartyErrors.refused("PARTY_CREDIT_NO_LIMIT",
                    "This customer has no credit rule, so there is nothing to override.");
        }
        BigDecimal amount = amount(amountText);
        String reason = CreditTermsService.reason(reasonText);
        Instant now = overrides.databaseNow();
        if (validUntil == null || !validUntil.isAfter(now)
                || validUntil.isAfter(now.plus(properties.overrideMaxHours(), ChronoUnit.HOURS))) {
            throw PartyErrors.invalid("PARTY_CREDIT_OVERRIDE_UNTIL_INVALID",
                    "Choose a time in the future, at most " + properties.overrideMaxHours() + " hours from now.");
        }
        UUID by = TenantContext.userId().orElse(null);
        CreditOverride active = overrides.findActiveForUpdate(tenantId, customerId).orElse(null);
        if (active != null) {
            if (active.isLive(now)) {
                throw alreadyInForce();
            }
            active.expire(by, now);
            overrides.flush(); // before the insert: the unique index allows one ACTIVE row
        }
        CreditOverride granted;
        try {
            granted = overrides.saveAndFlush(new CreditOverride(customer, amount, validUntil, reason, by, now));
        } catch (DataIntegrityViolationException e) {
            throw alreadyInForce();
        }
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("kind", "OVERRIDE_GRANTED");
        after.put("amount", TwoDecimals.text(amount));
        after.put("validUntil", validUntil.toString());
        after.put("reason", reason);
        audit.record(AuditEvent.of(AuditAction.GRANT, AuditEntity.CUSTOMER_CREDIT, customerId,
                "Allowed one bill above the credit limit of " + customer.getName()).after(after));
        return view(granted, now, people.names(tenantId));
    }

    @Transactional
    public CreditOverrideResponse revoke(UUID customerId, UUID overrideId) {
        UUID tenantId = TenantContext.requireTenantId();
        Party customer = customer(tenantId, customerId);
        CreditOverride override = overrides.findForUpdate(tenantId, customerId, overrideId)
                .orElseThrow(() -> new MarunthagamException(ErrorKind.NOT_FOUND, "PARTY_CREDIT_OVERRIDE_NOT_FOUND",
                        "This override doesn't exist."));
        Instant now = overrides.databaseNow();
        if (!override.isLive(now)) {
            throw PartyErrors.conflict("PARTY_CREDIT_OVERRIDE_NOT_ACTIVE",
                    "This override is already used, revoked or expired.");
        }
        override.revoke(TenantContext.userId().orElse(null), clock.instant());
        overrides.saveAndFlush(override);
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("kind", "OVERRIDE_REVOKED");
        after.put("amount", TwoDecimals.text(override.getAmount()));
        after.put("reason", override.getReason());
        audit.record(AuditEvent.of(AuditAction.REVOKE, AuditEntity.CUSTOMER_CREDIT, customerId,
                "Took back the credit override of " + customer.getName())
                .before(Map.of("amount", TwoDecimals.text(override.getAmount()))).after(after));
        return view(override, now, people.names(tenantId));
    }

    /** Newest first, including used, revoked and expired ones. */
    @Transactional(readOnly = true)
    public List<CreditOverrideResponse> list(UUID customerId) {
        UUID tenantId = TenantContext.requireTenantId();
        customer(tenantId, customerId);
        Map<UUID, String> names = people.names(tenantId);
        Instant now = overrides.databaseNow();
        return overrides.findOfParty(tenantId, customerId).stream().map(o -> view(o, now, names)).toList();
    }

    @Transactional(readOnly = true)
    public CreditStandingResponse standing(UUID customerId) {
        UUID tenantId = TenantContext.requireTenantId();
        Party c = customer(tenantId, customerId);
        CustomerDues.Dues d = dues.of(tenantId, customerId);
        List<String> warnings = CreditRules.breaches(c.effectiveCredit().limit(), d.outstanding(), blocksOnOverdue(c),
                d.overdue(), c.getCreditMaxOpenBills(), d.openBills(), c.getCreditMaxBillAgeDays(), d.oldestBillDays())
                .stream().map(b -> "Customer is " + b.words() + ".").toList();
        return mapper.toStanding(c, d, warnings, live(tenantId, customerId).orElse(null));
    }

    // ---------------------------------------------------------------- CreditGate (the sales posting)

    @Override
    @Transactional
    public Decision enforce(UUID tenantId, UUID customerId, BigDecimal outstanding, BigDecimal unposted,
            BigDecimal bill, UUID documentId) {
        Party customer = parties.findCustomer(tenantId, customerId).orElse(null);
        // PTY-12: the customer's own limit, else their group's.
        BigDecimal limit = customer == null ? null : customer.effectiveCredit().limit();
        BigDecimal exposure = outstanding.add(unposted).add(bill);
        BigDecimal shown = limit == null ? null : twoPlaces(limit);
        if (customer == null || bill.signum() == 0) {
            return new Decision(true, false, twoPlaces(exposure), shown, List.of());
        }
        List<CreditRules.Breach> broken = breaches(tenantId, customer, exposure);
        if (broken.isEmpty()) {
            return new Decision(true, false, twoPlaces(exposure), shown, broken);
        }
        Instant now = overrides.databaseNow();
        CreditOverride override = overrides.findActiveForUpdate(tenantId, customerId)
                .filter(o -> o.isLive(now) && o.covers(bill)).orElse(null);
        if (override == null) {
            return new Decision(false, false, twoPlaces(exposure), shown, broken);
        }
        override.use(bill, documentId, TenantContext.userId().orElse(null), clock.instant());
        overrides.saveAndFlush(override);
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("kind", "OVERRIDE_USED");
        after.put("amount", TwoDecimals.text(override.getAmount()));
        after.put("billValue", TwoDecimals.text(bill));
        after.put("documentId", documentId == null ? null : documentId.toString());
        after.put("reason", override.getReason());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.CUSTOMER_CREDIT, customerId,
                "A bill went past the credit rules of " + customer.getName() + " on an override").after(after));
        return new Decision(true, true, twoPlaces(exposure), shown, broken);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<ActiveOverride> activeOverride(UUID tenantId, UUID customerId) {
        return live(tenantId, customerId)
                .map(o -> new ActiveOverride(o.getId(), o.getAmount(), o.getValidUntil(), o.getReason()));
    }

    // ---------------------------------------------------------------- helpers

    private Party customer(UUID tenantId, UUID customerId) {
        return parties.findCustomer(tenantId, customerId).orElseThrow(PartyErrors::customerNotFound);
    }

    private Optional<CreditOverride> live(UUID tenantId, UUID customerId) {
        return overrides.findLive(tenantId, List.of(customerId), overrides.databaseNow()).stream().findFirst();
    }

    private boolean blocksOnOverdue(Party c) {
        return c.effectiveCredit().days() != null && settings.flag("credit.block_on_overdue");
    }

    /** The dues are only read when a rule beyond the value limit applies. */
    private List<CreditRules.Breach> breaches(UUID tenantId, Party c, BigDecimal exposure) {
        boolean overdue = blocksOnOverdue(c);
        CustomerDues.Dues d = overdue || c.getCreditMaxOpenBills() != null || c.getCreditMaxBillAgeDays() != null
                ? dues.of(tenantId, c.getId()) : null;
        return CreditRules.breaches(c.effectiveCredit().limit(), exposure, overdue,
                d == null ? BigDecimal.ZERO : d.overdue(), c.getCreditMaxOpenBills(), d == null ? 0 : d.openBills(),
                c.getCreditMaxBillAgeDays(), d == null ? null : d.oldestBillDays());
    }

    private BigDecimal amount(String text) {
        String raw = text == null ? "" : text.trim();
        if (!MONEY.matcher(raw).matches() || new BigDecimal(raw).signum() <= 0
                || new BigDecimal(raw).compareTo(properties.maxLimit()) > 0) {
            throw PartyErrors.invalid("PARTY_CREDIT_OVERRIDE_AMOUNT_INVALID",
                    "Enter the bill value you allow, above 0, with up to 2 decimals.");
        }
        return new BigDecimal(raw);
    }

    private CreditOverrideResponse view(CreditOverride o, Instant now, Map<UUID, String> names) {
        return mapper.toOverride(o, o.statusAt(now), names.get(o.getGrantedBy()),
                o.getRevokedBy() == null ? null : names.get(o.getRevokedBy()));
    }

    private static BigDecimal twoPlaces(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP);
    }

    private static MarunthagamException alreadyInForce() {
        return PartyErrors.conflict("PARTY_CREDIT_OVERRIDE_EXISTS",
                "This customer already has an override in force. Revoke it before granting another.");
    }
}

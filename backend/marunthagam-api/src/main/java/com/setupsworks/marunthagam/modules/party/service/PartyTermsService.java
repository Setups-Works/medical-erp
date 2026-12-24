package com.setupsworks.marunthagam.modules.party.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.money.CreditRules;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.party.repository.PartyGroupStore;
import com.setupsworks.marunthagam.modules.party.repository.PartyGroupStore.Terms;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * One supplier's or customer's opening balance (PTY-10) and a customer's group (PTY-12). Reading needs the view
 * permission of that kind of party; a doctor, an unknown id and another business's id are all 404. The party's own
 * version guards both changes. Audited.
 */
@Service
public class PartyTermsService {

    public static final String OPENING_MANAGE = "party.opening.manage";
    public static final String DISCOUNT_MANAGE = "party.discount.manage";

    private static final Pattern PERCENT = Pattern.compile("^\\d{1,3}(\\.\\d{1,2})?$");

    private static final Pattern MONEY = Pattern.compile("^\\d{1,12}(\\.\\d{1,2})?$");

    private final PartyGroupStore store;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    PartyTermsService(PartyGroupStore store, PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    /**
     * {@code openingSide}: DR = they owe us, CR = we owe them. Both null when there is no opening balance. The discounts
     * are the party's own (null = not set); {@code groupDiscountPct} is what the customer group would give instead.
     * Credit (PTY-07 / PTY-12, customers and retailers only; all null for a supplier): {@code creditLimit} /
     * {@code creditDays} are the customer's own stored values, {@code effectiveCreditLimit} /
     * {@code effectiveCreditDays} what applies (own, else the group's, null = none) and {@code creditTermsSource} is
     * OWN, GROUP (either value comes from the group) or NONE.
     */
    public record PartyTerms(UUID partyId, String groupId, String groupName, String openingBalance,
            String openingSide, long version, String discountPct, String cashDiscountPct, String specialDiscountPct,
            String maxDiscountPct, String groupDiscountPct, String groupMaxDiscountPct, String creditLimit,
            Integer creditDays, String effectiveCreditLimit, Integer effectiveCreditDays, String creditTermsSource) {
    }

    @Transactional(readOnly = true)
    public PartyTerms get(UUID partyId) {
        return view(partyId, load(TenantContext.requireTenantId(), partyId));
    }

    /** An empty or zero amount removes the opening balance. */
    @Transactional
    public PartyTerms setOpening(UUID partyId, String amount, String side, long version) {
        permissions.require(OPENING_MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Terms before = load(tenantId, partyId);
        requireNotMerged(before);
        String raw = amount == null ? "" : amount.trim();
        if (!raw.isEmpty() && !MONEY.matcher(raw).matches()) {
            throw CustomerGroupService.bad("PARTY_OPENING_AMOUNT_INVALID",
                    "Enter an amount in rupees, with up to 2 decimals.");
        }
        BigDecimal value = raw.isEmpty() || new BigDecimal(raw).signum() == 0 ? null : new BigDecimal(raw);
        String chosen = value == null ? null : side;
        if (value != null && !"DR".equals(chosen) && !"CR".equals(chosen)) {
            throw CustomerGroupService.bad("PARTY_OPENING_SIDE_REQUIRED", "Choose Dr or Cr.");
        }
        if (!store.setOpening(tenantId, partyId, value, chosen, version, TenantContext.userId().orElse(null),
                clock.instant())) {
            throw CustomerGroupService.conflict();
        }
        Terms after = load(tenantId, partyId);
        record(partyId, after, "Changed the opening balance", opening(before), opening(after));
        return view(partyId, after);
    }

    /** A blank percentage clears that default. */
    @Transactional
    public PartyTerms setDiscounts(UUID partyId, String discount, String cash, String special, String maxDiscount,
            long version) {
        permissions.require(DISCOUNT_MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Terms before = load(tenantId, partyId);
        requireNotMerged(before);
        if (!store.setDiscounts(tenantId, partyId, percent(discount), percent(cash), percent(special),
                percent(maxDiscount, "PARTY_DISCOUNT_MAX_INVALID",
                        "Enter a maximum discount from 0 to 100, with up to 2 decimals."),
                version, TenantContext.userId().orElse(null), clock.instant())) {
            throw CustomerGroupService.conflict();
        }
        Terms after = load(tenantId, partyId);
        record(partyId, after, "Changed the default discounts", discounts(before), discounts(after));
        return view(partyId, after);
    }

    private static BigDecimal percent(String text) {
        return percent(text, "PARTY_DISCOUNT_INVALID",
                "Enter a percentage from 0 to 100, with up to 2 decimals.");
    }

    private static BigDecimal percent(String text, String code, String message) {
        String s = text == null ? "" : text.trim();
        if (s.isEmpty()) {
            return null;
        }
        if (!PERCENT.matcher(s).matches() || new BigDecimal(s).compareTo(new BigDecimal("100")) > 0) {
            throw CustomerGroupService.bad(code, message);
        }
        return new BigDecimal(s);
    }

    private static Map<String, Object> discounts(Terms t) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("discountPct", text(t.discountPct()));
        m.put("cashDiscountPct", text(t.cashDiscountPct()));
        m.put("specialDiscountPct", text(t.specialDiscountPct()));
        m.put("maxDiscountPct", text(t.maxDiscountPct()));
        return m;
    }

    /** {@code groupId} null takes the customer out of their group. A switched-off group takes no new customers. */
    @Transactional
    public PartyTerms setGroup(UUID partyId, UUID groupId, long version) {
        permissions.require(CustomerGroupService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Terms before = load(tenantId, partyId);
        requireNotMerged(before);
        if ("SUPPLIER".equals(before.partyType())) {
            throw CustomerGroupService.bad("PARTY_GROUP_CUSTOMERS_ONLY", "Only customers and retailers have groups.");
        }
        if (groupId != null && !groupId.equals(before.groupId())) {
            var group = store.group(tenantId, groupId).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                    "PARTY_GROUP_NOT_FOUND", "This customer group doesn't exist."));
            if (!group.active()) {
                throw CustomerGroupService.bad("PARTY_GROUP_INACTIVE", "This group is switched off.");
            }
        }
        if (!store.setGroup(tenantId, partyId, groupId, version, TenantContext.userId().orElse(null),
                clock.instant())) {
            throw CustomerGroupService.conflict();
        }
        Terms after = load(tenantId, partyId);
        record(partyId, after, "Changed the customer group", group(before), group(after));
        return view(partyId, after);
    }

    private static void requireNotMerged(Terms t) {
        if (t.merged()) {
            throw PartyMergeService.merged();
        }
    }

    private Terms load(UUID tenantId, UUID partyId) {
        Terms terms = store.terms(tenantId, partyId).filter(t -> !"DOCTOR".equals(t.partyType()))
                .orElseThrow(PartyTermsService::notFound);
        permissions.require("SUPPLIER".equals(terms.partyType()) ? SupplierListService.VIEW : CustomerListService.VIEW);
        return terms;
    }

    private void record(UUID partyId, Terms terms, String summary, Map<String, Object> before,
            Map<String, Object> after) {
        audit.record(AuditEvent.of(AuditAction.UPDATE,
                "SUPPLIER".equals(terms.partyType()) ? AuditEntity.SUPPLIER : AuditEntity.CUSTOMER, partyId, summary)
                .before(before).after(after));
    }

    private static Map<String, Object> opening(Terms t) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("openingBalance", text(t.openingBalance()));
        m.put("openingSide", t.openingSide());
        return m;
    }

    private static Map<String, Object> group(Terms t) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("group", t.groupName());
        return m;
    }

    private static String text(BigDecimal v) {
        return v == null ? null : v.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static PartyTerms view(UUID id, Terms t) {
        boolean customer = !"SUPPLIER".equals(t.partyType());
        var e = CreditRules.effective(t.creditLimit(), t.creditDays(), t.groupCreditLimit(), t.groupCreditDays());
        return new PartyTerms(id, t.groupId() == null ? null : t.groupId().toString(), t.groupName(),
                text(t.openingBalance()), t.openingSide(), t.version(), text(t.discountPct()),
                text(t.cashDiscountPct()), text(t.specialDiscountPct()), text(t.maxDiscountPct()),
                text(t.groupDiscountPct()), text(t.groupMaxDiscountPct()),
                customer ? text(t.creditLimit()) : null, customer ? t.creditDays() : null,
                customer ? text(e.limit()) : null, customer ? e.days() : null,
                customer ? e.source().name() : null);
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "PARTY_NOT_FOUND", "This supplier or customer doesn't exist.");
    }
}

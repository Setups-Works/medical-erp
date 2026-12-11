package com.setupsworks.meno.modules.party.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.meno.common.error.MenoException;
import com.setupsworks.meno.modules.audit.api.AuditAction;
import com.setupsworks.meno.modules.audit.api.AuditEntity;
import com.setupsworks.meno.modules.audit.api.AuditEvent;
import com.setupsworks.meno.modules.audit.api.AuditRecorder;
import com.setupsworks.meno.modules.party.repository.PartyGroupStore;
import com.setupsworks.meno.modules.party.repository.PartyGroupStore.Terms;
import com.setupsworks.meno.security.PermissionChecker;
import com.setupsworks.meno.security.TenantContext;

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

    /** {@code openingSide}: DR = they owe us, CR = we owe them. Both null when there is no opening balance. */
    public record PartyTerms(UUID partyId, String groupId, String groupName, String openingBalance,
            String openingSide, long version) {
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

    /** {@code groupId} null takes the customer out of their group. A switched-off group takes no new customers. */
    @Transactional
    public PartyTerms setGroup(UUID partyId, UUID groupId, long version) {
        permissions.require(CustomerGroupService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Terms before = load(tenantId, partyId);
        if ("SUPPLIER".equals(before.partyType())) {
            throw CustomerGroupService.bad("PARTY_GROUP_CUSTOMERS_ONLY", "Only customers and retailers have groups.");
        }
        if (groupId != null && !groupId.equals(before.groupId())) {
            var group = store.group(tenantId, groupId).orElseThrow(() -> new MenoException(HttpStatus.NOT_FOUND,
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
        return new PartyTerms(id, t.groupId() == null ? null : t.groupId().toString(), t.groupName(),
                text(t.openingBalance()), t.openingSide(), t.version());
    }

    private static MenoException notFound() {
        return new MenoException(HttpStatus.NOT_FOUND, "PARTY_NOT_FOUND", "This supplier or customer doesn't exist.");
    }
}

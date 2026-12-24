package com.setupsworks.marunthagam.modules.party.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.party.api.PartyInterestTerms;
import com.setupsworks.marunthagam.modules.party.repository.PartyInterestStore;
import com.setupsworks.marunthagam.modules.party.repository.PartyInterestStore.Row;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists.LookupItem;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Interest on overdue of a supplier or customer (PTY-29): a rate in % and a basis (simple on 365 or 360 days, or compound
 * monthly), both or neither. The whole feature is the tenant setting {@code party.interest_enabled}, off by default (R-06:
 * interest is part of the value of supply and carries GST, but the rate and basis are the business's own agreement with
 * the party). The party's version guards a change; a merged party can't be changed; audited, changed fields only.
 */
@Service
public class PartyInterestService implements PartyInterestTerms {

    public static final String MANAGE = "party.interest.manage";
    public static final String SETTING = "party.interest_enabled";
    static final String BASES = "interest_basis";
    private static final Pattern RATE = Pattern.compile("^\\d{1,3}(\\.\\d{1,4})?$");

    private final PartyInterestStore store;
    private final LookupLists lookups;
    private final SettingsFacade settings;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    PartyInterestService(PartyInterestStore store, LookupLists lookups, SettingsFacade settings,
            PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.lookups = lookups;
        this.settings = settings;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "PartyInterestTermsView")
    public record InterestView(UUID partyId, boolean enabled, String ratePct, String basis, String basisLabel,
            long version, List<LookupItem> bases) {
    }

    @Transactional(readOnly = true)
    public InterestView get(UUID partyId) {
        return view(partyId, load(TenantContext.requireTenantId(), partyId));
    }

    /** A null rate and basis clear the interest. */
    @Transactional
    public InterestView set(UUID partyId, String rateText, String basis, long version) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Row before = load(tenantId, partyId);
        if (before.merged()) {
            throw PartyMergeService.merged();
        }
        if (!settings.flag(SETTING)) {
            throw unprocessable("PARTY_INTEREST_OFF", "Interest on overdue is switched off. Turn it on in Settings first.");
        }
        String chosen = blankToNull(basis);
        String rate = blankToNull(rateText);
        if ((rate == null) != (chosen == null)) {
            throw unprocessable("PARTY_INTEREST_INCOMPLETE", "Enter both the rate and the basis, or neither.");
        }
        BigDecimal pct = null;
        if (rate != null) {
            if (!RATE.matcher(rate).matches() || new BigDecimal(rate).signum() <= 0 || new BigDecimal(rate).compareTo(new BigDecimal("100")) > 0) {
                throw unprocessable("PARTY_INTEREST_RATE_INVALID", "Enter a rate above 0 and up to 100, with up to 4 decimals.");
            }
            pct = new BigDecimal(rate);
            if (!lookups.contains(BASES, chosen)) {
                throw unprocessable("PARTY_INTEREST_BASIS_INVALID", "Choose a basis from the list.");
            }
        }
        if (!store.set(tenantId, partyId, pct, chosen, version, TenantContext.userId().orElse(null), clock.instant())) {
            throw CustomerGroupService.conflict();
        }
        Row after = load(tenantId, partyId);
        Map<String, Object> was = new LinkedHashMap<>();
        Map<String, Object> now = new LinkedHashMap<>();
        if (before.interestPct() == null ? after.interestPct() != null : (after.interestPct() == null
                || before.interestPct().compareTo(after.interestPct()) != 0)) {
            was.put("interestPct", before.interestPct() == null ? null : before.interestPct().toPlainString());
            now.put("interestPct", after.interestPct() == null ? null : after.interestPct().toPlainString());
        }
        if (!Objects.equals(before.interestBasis(), after.interestBasis())) {
            was.put("interestBasis", before.interestBasis());
            now.put("interestBasis", after.interestBasis());
        }
        if (!now.isEmpty()) {
            audit.record(AuditEvent.of(AuditAction.UPDATE,
                    "SUPPLIER".equals(after.partyType()) ? AuditEntity.SUPPLIER : AuditEntity.CUSTOMER, partyId,
                    "Changed the interest on overdue").before(was).after(now));
        }
        return view(partyId, after);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Terms> find(UUID tenantId, UUID partyId) {
        return store.find(tenantId, partyId).filter(r -> r.interestPct() != null)
                .map(r -> new Terms(r.interestPct(), r.interestBasis()));
    }

    private Row load(UUID tenantId, UUID partyId) {
        Row row = store.find(tenantId, partyId).filter(r -> !"DOCTOR".equals(r.partyType()))
                .orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "PARTY_NOT_FOUND",
                        "This supplier or customer doesn't exist."));
        permissions.require("SUPPLIER".equals(row.partyType()) ? SupplierListService.VIEW : CustomerListService.VIEW);
        return row;
    }

    private InterestView view(UUID partyId, Row r) {
        List<LookupItem> bases = lookups.options(BASES);
        String label = r.interestBasis() == null ? null : bases.stream().filter(b -> b.code().equals(r.interestBasis()))
                .map(LookupItem::label).findFirst().orElse(r.interestBasis());
        return new InterestView(partyId, settings.flag(SETTING),
                r.interestPct() == null ? null : r.interestPct().stripTrailingZeros().toPlainString(),
                r.interestBasis(), label, r.version(), bases);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static MarunthagamException unprocessable(String code, String message) {
        return new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, code, message);
    }
}

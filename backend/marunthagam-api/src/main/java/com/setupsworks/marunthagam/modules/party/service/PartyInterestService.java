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

import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.party.api.PartyInterestTerms;
import com.setupsworks.marunthagam.modules.party.domain.Party;
import com.setupsworks.marunthagam.modules.party.dto.request.PartyInterestRequest;
import com.setupsworks.marunthagam.modules.party.dto.response.PartyInterestResponse;
import com.setupsworks.marunthagam.modules.party.mapper.PartyInterestMapper;
import com.setupsworks.marunthagam.modules.party.repository.PartyRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists.LookupItem;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.TenantContext;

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

    static final String SETTING = "party.interest_enabled";
    static final String BASES = "interest_basis";
    private static final Pattern RATE = Pattern.compile("^\\d{1,3}(\\.\\d{1,4})?$");

    private final PartyAccess access;
    private final PartyRepository parties;
    private final PartyInterestMapper mapper;
    private final LookupLists lookups;
    private final SettingsFacade settings;
    private final AuditRecorder audit;
    private final Clock clock;

    PartyInterestService(PartyAccess access, PartyRepository parties, PartyInterestMapper mapper, LookupLists lookups,
            SettingsFacade settings, AuditRecorder audit, Clock clock) {
        this.access = access;
        this.parties = parties;
        this.mapper = mapper;
        this.lookups = lookups;
        this.settings = settings;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PartyInterestResponse get(UUID partyId) {
        return response(access.read(partyId));
    }

    /** A blank rate and basis clear the interest. */
    @Transactional
    public PartyInterestResponse set(UUID partyId, PartyInterestRequest request, long version) {
        Party party = access.forChange(partyId);
        if (!settings.flag(SETTING)) {
            throw PartyErrors.refused("PARTY_INTEREST_OFF",
                    "Interest on overdue is switched off. Turn it on in Settings first.");
        }
        String basis = blankToNull(request.basis());
        String rate = blankToNull(request.ratePct());
        if ((rate == null) != (basis == null)) {
            throw PartyErrors.refused("PARTY_INTEREST_INCOMPLETE", "Enter both the rate and the basis, or neither.");
        }
        if (rate != null && (!RATE.matcher(rate).matches() || new BigDecimal(rate).signum() <= 0
                || new BigDecimal(rate).compareTo(new BigDecimal("100")) > 0)) {
            throw PartyErrors.refused("PARTY_INTEREST_RATE_INVALID",
                    "Enter a rate above 0 and up to 100, with up to 4 decimals.");
        }
        if (basis != null && !lookups.contains(BASES, basis)) {
            throw PartyErrors.refused("PARTY_INTEREST_BASIS_INVALID", "Choose a basis from the list.");
        }
        PartyAccess.requireVersion(party, version);
        BigDecimal rateBefore = party.getInterestPct();
        String basisBefore = party.getInterestBasis();
        party.changeInterest(rate == null ? null : new BigDecimal(rate), basis, TenantContext.userId().orElse(null),
                clock.instant());
        parties.saveAndFlush(party);
        Map<String, Object> was = new LinkedHashMap<>();
        Map<String, Object> now = new LinkedHashMap<>();
        // Both have the column's 4 decimals, so equals compares the values.
        if (!Objects.equals(rateBefore, party.getInterestPct())) {
            was.put("interestPct", rateBefore == null ? null : rateBefore.toPlainString());
            now.put("interestPct", party.getInterestPct() == null ? null : party.getInterestPct().toPlainString());
        }
        if (!Objects.equals(basisBefore, basis)) {
            was.put("interestBasis", basisBefore);
            now.put("interestBasis", basis);
        }
        if (!now.isEmpty()) {
            audit.record(AuditEvent.of(AuditAction.UPDATE, PartyAccess.auditEntity(party), partyId,
                    "Changed the interest on overdue").before(was).after(now));
        }
        return response(party);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Terms> find(UUID tenantId, UUID partyId) {
        return parties.findByTenantIdAndId(tenantId, partyId).filter(p -> p.getInterestPct() != null)
                .map(p -> new Terms(p.getInterestPct(), p.getInterestBasis()));
    }

    private PartyInterestResponse response(Party party) {
        List<LookupItem> bases = lookups.options(BASES);
        String basis = party.getInterestBasis();
        String label = basis == null ? null : bases.stream().filter(b -> b.code().equals(basis))
                .map(LookupItem::label).findFirst().orElse(basis);
        return mapper.toResponse(party, settings.flag(SETTING), label, bases);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}

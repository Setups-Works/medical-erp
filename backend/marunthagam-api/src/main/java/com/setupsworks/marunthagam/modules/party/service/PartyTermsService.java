package com.setupsworks.marunthagam.modules.party.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.money.CreditRules;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.party.domain.CustomerGroup;
import com.setupsworks.marunthagam.modules.party.domain.DiscountDefaults;
import com.setupsworks.marunthagam.modules.party.domain.Party;
import com.setupsworks.marunthagam.modules.party.dto.request.OpeningBalanceRequest;
import com.setupsworks.marunthagam.modules.party.dto.request.PartyDiscountsRequest;
import com.setupsworks.marunthagam.modules.party.dto.response.PartyTermsResponse;
import com.setupsworks.marunthagam.modules.party.mapper.PartyTermsMapper;
import com.setupsworks.marunthagam.modules.party.mapper.TwoDecimals;
import com.setupsworks.marunthagam.modules.party.repository.CustomerGroupRepository;
import com.setupsworks.marunthagam.modules.party.repository.PartyRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * One supplier's or customer's opening balance (PTY-10), default discounts and, for a customer, the group (PTY-12). The
 * controller checks the permission of the action, {@link PartyAccess} the view permission of that kind of party. The
 * party's own version guards every change. Audited.
 */
@Service
public class PartyTermsService {

    /** Also what the opening-balance imports need. */
    static final String OPENING_MANAGE = "party.opening.manage";

    private static final Pattern MONEY = Pattern.compile("^\\d{1,12}(\\.\\d{1,2})?$");

    private final PartyAccess access;
    private final PartyRepository parties;
    private final CustomerGroupRepository groups;
    private final PartyTermsMapper mapper;
    private final AuditRecorder audit;
    private final Clock clock;

    PartyTermsService(PartyAccess access, PartyRepository parties, CustomerGroupRepository groups,
            PartyTermsMapper mapper, AuditRecorder audit, Clock clock) {
        this.access = access;
        this.parties = parties;
        this.groups = groups;
        this.mapper = mapper;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PartyTermsResponse get(UUID partyId) {
        return response(access.read(partyId));
    }

    /** An empty or zero amount removes the opening balance. */
    @Transactional
    public PartyTermsResponse setOpening(UUID partyId, OpeningBalanceRequest request, long version) {
        Party party = access.forChange(partyId);
        String raw = request.amount() == null ? "" : request.amount().trim();
        if (!raw.isEmpty() && !MONEY.matcher(raw).matches()) {
            throw PartyErrors.invalid("PARTY_OPENING_AMOUNT_INVALID",
                    "Enter an amount in rupees, with up to 2 decimals.");
        }
        BigDecimal value = raw.isEmpty() || new BigDecimal(raw).signum() == 0 ? null : new BigDecimal(raw);
        String side = request.side();
        if (value != null && !Party.DEBIT.equals(side) && !Party.CREDIT.equals(side)) {
            throw PartyErrors.invalid("PARTY_OPENING_SIDE_REQUIRED", "Choose Dr or Cr.");
        }
        PartyAccess.requireVersion(party, version);
        Map<String, Object> before = opening(party);
        party.changeOpening(value, side, userId(), clock.instant());
        return saved(party, "Changed the opening balance", before, opening(party));
    }

    /** A blank percentage clears that default. */
    @Transactional
    public PartyTermsResponse setDiscounts(UUID partyId, PartyDiscountsRequest request, long version) {
        Party party = access.forChange(partyId);
        DiscountDefaults next = new DiscountDefaults(percent(request.discountPct()), percent(request.cashDiscountPct()),
                percent(request.specialDiscountPct()),
                CustomerGroupService.percent(request.maxDiscountPct(), "PARTY_DISCOUNT_MAX_INVALID",
                        "Enter a maximum discount from 0 to 100, with up to 2 decimals."));
        PartyAccess.requireVersion(party, version);
        Map<String, Object> before = discounts(party);
        party.changeDiscounts(next, userId(), clock.instant());
        return saved(party, "Changed the default discounts", before, discounts(party));
    }

    /** {@code groupId} null takes the customer out of their group. A switched-off group takes no new customers. */
    @Transactional
    public PartyTermsResponse setGroup(UUID partyId, UUID groupId, long version) {
        Party party = access.forChange(partyId);
        if (party.isSupplier()) {
            throw PartyErrors.invalid("PARTY_GROUP_CUSTOMERS_ONLY", "Only customers and retailers have groups.");
        }
        CustomerGroup current = party.getGroup();
        CustomerGroup next = groupId == null ? null
                : current != null && groupId.equals(current.getId()) ? current : openGroup(party, groupId);
        PartyAccess.requireVersion(party, version);
        Map<String, Object> before = group(party);
        party.changeGroup(next, userId(), clock.instant());
        return saved(party, "Changed the customer group", before, group(party));
    }

    private CustomerGroup openGroup(Party party, UUID groupId) {
        CustomerGroup group = groups.findByTenantIdAndId(party.getTenantId(), groupId)
                .orElseThrow(CustomerGroupService::notFound);
        if (!group.isActive()) {
            throw PartyErrors.invalid("PARTY_GROUP_INACTIVE", "This group is switched off.");
        }
        return group;
    }

    private PartyTermsResponse saved(Party party, String summary, Map<String, Object> before,
            Map<String, Object> after) {
        parties.saveAndFlush(party);
        audit.record(AuditEvent.of(AuditAction.UPDATE, PartyAccess.auditEntity(party), party.getId(), summary)
                .before(before).after(after));
        return response(party);
    }

    private PartyTermsResponse response(Party party) {
        CustomerGroup group = party.getGroup();
        return mapper.toResponse(party, party.isSupplier() ? null
                : CreditRules.effective(party.getCreditLimit(), party.getCreditDays(),
                        group == null ? null : group.getCreditLimit(), group == null ? null : group.getCreditDays()));
    }

    private static BigDecimal percent(String text) {
        return CustomerGroupService.percent(text, "PARTY_DISCOUNT_INVALID",
                "Enter a percentage from 0 to 100, with up to 2 decimals.");
    }

    private static UUID userId() {
        return TenantContext.userId().orElse(null);
    }

    private static Map<String, Object> discounts(Party party) {
        DiscountDefaults d = party.discounts();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("discountPct", TwoDecimals.text(d.discountPct()));
        m.put("cashDiscountPct", TwoDecimals.text(d.cashDiscountPct()));
        m.put("specialDiscountPct", TwoDecimals.text(d.specialDiscountPct()));
        m.put("maxDiscountPct", TwoDecimals.text(d.maxDiscountPct()));
        return m;
    }

    private static Map<String, Object> opening(Party party) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("openingBalance", TwoDecimals.text(party.getOpeningBalance()));
        m.put("openingSide", party.getOpeningSide());
        return m;
    }

    private static Map<String, Object> group(Party party) {
        Map<String, Object> m = new HashMap<>(); // the name may be null
        m.put("group", party.getGroup() == null ? null : party.getGroup().getName());
        return m;
    }
}

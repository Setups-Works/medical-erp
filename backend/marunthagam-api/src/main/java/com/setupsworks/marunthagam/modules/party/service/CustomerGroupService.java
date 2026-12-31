package com.setupsworks.marunthagam.modules.party.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.party.api.CustomerPriceList;
import com.setupsworks.marunthagam.modules.party.api.PriceLists;
import com.setupsworks.marunthagam.modules.party.api.PriceLists.PriceListRef;
import com.setupsworks.marunthagam.modules.party.domain.CustomerGroup;
import com.setupsworks.marunthagam.modules.party.domain.GroupTerms;
import com.setupsworks.marunthagam.modules.party.dto.request.CustomerGroupRequest;
import com.setupsworks.marunthagam.modules.party.dto.response.CustomerGroupListResponse;
import com.setupsworks.marunthagam.modules.party.dto.response.CustomerGroupOptionsResponse;
import com.setupsworks.marunthagam.modules.party.dto.response.CustomerGroupResponse;
import com.setupsworks.marunthagam.modules.party.mapper.CustomerGroupMapper;
import com.setupsworks.marunthagam.modules.party.mapper.TwoDecimals;
import com.setupsworks.marunthagam.modules.party.repository.CustomerGroupRepository;
import com.setupsworks.marunthagam.modules.party.repository.CustomerGroupRepository.Members;
import com.setupsworks.marunthagam.modules.party.repository.CustomerGroupTypeRepository;
import com.setupsworks.marunthagam.modules.party.repository.PartyRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Customer groups (PTY-12): a name with the default discount and credit terms of its customers. Never deleted, only
 * switched off. Money and percent are decimal strings. Audited; edits are optimistic (If-Match = version). The controller
 * checks the permission.
 */
@Service
public class CustomerGroupService implements CustomerPriceList {

    private static final Pattern PERCENT = Pattern.compile("^\\d{1,3}(\\.\\d{1,2})?$");
    private static final Pattern MONEY = Pattern.compile("^\\d{1,12}(\\.\\d{1,2})?$");
    private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}");
    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final String NAME_INDEX = "ux_party_group_name";

    private final CustomerGroupRepository groups;
    private final CustomerGroupTypeRepository types;
    private final PartyRepository parties;
    private final CustomerGroupMapper mapper;
    private final PriceLists priceLists;
    private final AuditRecorder audit;
    private final Clock clock;

    CustomerGroupService(CustomerGroupRepository groups, CustomerGroupTypeRepository types, PartyRepository parties,
            CustomerGroupMapper mapper, PriceLists priceLists, AuditRecorder audit, Clock clock) {
        this.groups = groups;
        this.types = types;
        this.parties = parties;
        this.mapper = mapper;
        this.priceLists = priceLists;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public CustomerGroupListResponse list() {
        return new CustomerGroupListResponse(responses(groups.findInOrder(TenantContext.requireTenantId())));
    }

    /** The group types and the active price lists to choose from. */
    @Transactional(readOnly = true)
    public CustomerGroupOptionsResponse options() {
        return new CustomerGroupOptionsResponse(
                types.findAllByOrderBySortOrder().stream().map(mapper::toOption).toList(),
                priceLists.all(TenantContext.requireTenantId()).stream().filter(PriceListRef::active).toList());
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<UUID> priceListOf(UUID tenantId, UUID partyId) {
        return parties.findPriceListId(tenantId, partyId);
    }

    @Transactional
    public CustomerGroupResponse create(CustomerGroupRequest request) {
        UUID tenantId = TenantContext.requireTenantId();
        GroupTerms terms = checked(request);
        checkChoices(tenantId, terms, null);
        CustomerGroup saved = save(new CustomerGroup(tenantId, terms, TenantContext.userId().orElse(null),
                clock.instant()));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.CUSTOMER_GROUP, saved.getId(),
                "Added customer group " + saved.getName()).after(values(saved)));
        return responses(List.of(saved)).getFirst();
    }

    @Transactional
    public CustomerGroupResponse update(UUID id, CustomerGroupRequest request, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        CustomerGroup group = groups.findForUpdate(tenantId, id).orElseThrow(CustomerGroupService::notFound);
        GroupTerms terms = checked(request);
        checkChoices(tenantId, terms, group.getPriceListId());
        if (group.getVersion() != version) {
            throw PartyErrors.conflict();
        }
        Map<String, Object> before = values(group);
        group.change(terms, TenantContext.userId().orElse(null), clock.instant());
        save(group);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.CUSTOMER_GROUP, id,
                "Changed customer group " + group.getName()).before(before).after(values(group)));
        return responses(List.of(group)).getFirst();
    }

    /** Writes at once, so a name that is taken is answered here. */
    private CustomerGroup save(CustomerGroup group) {
        try {
            return groups.saveAndFlush(group);
        } catch (DataIntegrityViolationException e) {
            if (String.valueOf(e.getMostSpecificCause().getMessage()).contains(NAME_INDEX)) {
                throw new MarunthagamException(ErrorKind.CONFLICT, "PARTY_GROUP_NAME_TAKEN",
                        "You already have a group with this name.");
            }
            throw e;
        }
    }

    /**
     * A type and a price list must be ones on offer; the list already on the group ({@code current}) may stay after it is
     * switched off.
     */
    private void checkChoices(UUID tenantId, GroupTerms next, UUID current) {
        if (next.groupType() != null && !types.existsByCode(next.groupType())) {
            throw PartyErrors.invalid("PARTY_GROUP_TYPE_INVALID", "Choose a group type from the list.");
        }
        UUID list = next.priceListId();
        if (list != null && !list.equals(current)
                && priceLists.all(tenantId).stream().noneMatch(l -> l.id().equals(list) && l.active())) {
            throw PartyErrors.invalid("PARTY_GROUP_PRICE_LIST_INVALID", "Choose an active price list.");
        }
    }

    private List<CustomerGroupResponse> responses(List<CustomerGroup> found) {
        if (found.isEmpty()) {
            return List.of();
        }
        UUID tenantId = TenantContext.requireTenantId();
        Map<UUID, Long> customers = groups.memberCounts(tenantId, found.stream().map(CustomerGroup::getId).toList())
                .stream().collect(Collectors.toMap(Members::getGroupId, Members::getTotal));
        Map<UUID, String> lists = found.stream().allMatch(g -> g.getPriceListId() == null) ? Map.of()
                : priceLists.all(tenantId).stream().collect(Collectors.toMap(PriceListRef::id, PriceListRef::name));
        return found.stream().map(g -> mapper.toResponse(g, customers.getOrDefault(g.getId(), 0L),
                g.getPriceListId() == null ? null : lists.get(g.getPriceListId()))).toList();
    }

    private static GroupTerms checked(CustomerGroupRequest in) {
        String name = in.name() == null ? "" : SearchText.tidy(in.name());
        if (name.isEmpty() || name.length() > 100 || CONTROL.matcher(name).find()) {
            throw PartyErrors.invalid("PARTY_GROUP_NAME_INVALID", "Enter a name of up to 100 characters.");
        }
        BigDecimal discount = percent(in.discountPct(), "PARTY_GROUP_DISCOUNT_INVALID",
                "Enter a discount from 0 to 100, with up to 2 decimals.");
        BigDecimal maxDiscount = percent(in.maxDiscountPct(), "PARTY_GROUP_MAX_DISCOUNT_INVALID",
                "Enter a maximum discount from 0 to 100, with up to 2 decimals.");
        BigDecimal limit = decimal(in.creditLimit(), MONEY, "PARTY_GROUP_LIMIT_INVALID",
                "Enter a credit limit in rupees, with up to 2 decimals.");
        if (in.creditDays() != null && (in.creditDays() < 0 || in.creditDays() > 365)) {
            throw PartyErrors.invalid("PARTY_GROUP_DAYS_INVALID", "Enter credit days from 0 to 365.");
        }
        return new GroupTerms(name, discount, maxDiscount, limit, in.creditDays(), in.active(),
                in.groupType() == null || in.groupType().isBlank() ? null : in.groupType(), in.priceListId());
    }

    /** Null for blank text. */
    static BigDecimal percent(String raw, String code, String message) {
        BigDecimal value = decimal(raw, PERCENT, code, message);
        if (value != null && value.compareTo(HUNDRED) > 0) {
            throw PartyErrors.invalid(code, message);
        }
        return value;
    }

    private static BigDecimal decimal(String raw, Pattern pattern, String code, String message) {
        String s = raw == null ? "" : raw.trim();
        if (s.isEmpty()) {
            return null;
        }
        if (!pattern.matcher(s).matches()) {
            throw PartyErrors.invalid(code, message);
        }
        return new BigDecimal(s);
    }

    private static Map<String, Object> values(CustomerGroup g) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", g.getName());
        m.put("discountPct", TwoDecimals.text(g.getDiscountPct()));
        m.put("maxDiscountPct", TwoDecimals.text(g.getMaxDiscountPct()));
        m.put("creditLimit", TwoDecimals.text(g.getCreditLimit()));
        m.put("creditDays", g.getCreditDays());
        m.put("active", g.isActive());
        m.put("groupType", g.getGroupType());
        m.put("priceListId", g.getPriceListId() == null ? null : g.getPriceListId().toString());
        return m;
    }

    static MarunthagamException notFound() {
        return new MarunthagamException(ErrorKind.NOT_FOUND, "PARTY_GROUP_NOT_FOUND",
                "This customer group doesn't exist.");
    }
}

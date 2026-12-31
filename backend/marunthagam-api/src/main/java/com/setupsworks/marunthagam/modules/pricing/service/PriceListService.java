package com.setupsworks.marunthagam.modules.pricing.service;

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
import com.setupsworks.marunthagam.modules.approval.api.ApprovalGate;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.party.api.PriceLists;
import com.setupsworks.marunthagam.modules.pricing.api.PriceListRates;
import com.setupsworks.marunthagam.modules.pricing.domain.PriceList;
import com.setupsworks.marunthagam.modules.pricing.domain.PriceListItem;
import com.setupsworks.marunthagam.modules.pricing.dto.request.CreatePriceListRequest;
import com.setupsworks.marunthagam.modules.pricing.dto.request.PriceRateRequest;
import com.setupsworks.marunthagam.modules.pricing.dto.request.UpdatePriceListRequest;
import com.setupsworks.marunthagam.modules.pricing.dto.response.PriceListResponse;
import com.setupsworks.marunthagam.modules.pricing.dto.response.PriceListSetResponse;
import com.setupsworks.marunthagam.modules.pricing.dto.response.PriceRatePageResponse;
import com.setupsworks.marunthagam.modules.pricing.mapper.PriceListMapper;
import com.setupsworks.marunthagam.modules.pricing.repository.PriceListItemRepository;
import com.setupsworks.marunthagam.modules.pricing.repository.PriceListItemRepository.ListSize;
import com.setupsworks.marunthagam.modules.pricing.repository.PriceListRepository;
import com.setupsworks.marunthagam.modules.pricing.repository.PricingNameRepository;
import com.setupsworks.marunthagam.modules.pricing.repository.PricingNameRepository.ItemLabel;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Price lists (PRC-02): named lists of selling rates before GST. A list is never deleted, only switched off; a rate may be
 * removed. Audited. The controller checks the permission.
 */
@Service
public class PriceListService implements PriceLists, PriceListRates {

    private static final Pattern RATE = Pattern.compile("^\\d{1,10}(\\.\\d{1,4})?$");
    private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}");

    private static final String NAME_INDEX = "ux_price_list_name";

    private final PriceListRepository lists;
    private final PriceListItemRepository rates;
    private final PricingNameRepository names;
    private final PriceListMapper mapper;
    private final AuditRecorder audit;
    private final Clock clock;
    private final ApprovalGate approvals;

    PriceListService(PriceListRepository lists, PriceListItemRepository rates, PricingNameRepository names,
            PriceListMapper mapper, AuditRecorder audit, Clock clock, ApprovalGate approvals) {
        this.lists = lists;
        this.rates = rates;
        this.names = names;
        this.mapper = mapper;
        this.audit = audit;
        this.clock = clock;
        this.approvals = approvals;
    }

    @Transactional(readOnly = true)
    public PriceListSetResponse lists() {
        UUID tenantId = TenantContext.requireTenantId();
        Map<UUID, Long> sizes = rates.sizes(tenantId).stream()
                .collect(Collectors.toMap(ListSize::getListId, ListSize::getItems));
        return new PriceListSetResponse(lists.findInOrder(tenantId).stream()
                .map(l -> mapper.toResponse(l, sizes.getOrDefault(l.getId(), 0L))).toList());
    }

    @Transactional
    public PriceListResponse create(CreatePriceListRequest request) {
        UUID tenantId = TenantContext.requireTenantId();
        String name = name(request.name());
        PriceList list = save(new PriceList(tenantId, name, userId(), clock.instant()));
        approvals.requireSecondPerson("SETTING_PRICE", "ADD|" + name, "Add price list " + name);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.PRICE_LIST, list.getId(), "Added price list " + name)
                .after(values(name, true)));
        return mapper.toResponse(list, 0);
    }

    @Transactional
    public PriceListResponse update(UUID id, UpdatePriceListRequest request, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        PriceList list = lists.findForUpdate(tenantId, id).orElseThrow(PricingErrors::priceListNotFound);
        String name = name(request.name());
        boolean active = request.active();
        if (list.getVersion() != version) {
            throw PricingErrors.versionConflict();
        }
        String nameBefore = list.getName();
        boolean activeBefore = list.isActive();
        if (!name.equals(nameBefore) || active != activeBefore) {
            approvals.requireSecondPerson("SETTING_PRICE", "EDIT|" + id + "|" + version + "|" + active + "|" + name,
                    "Change price list " + nameBefore + " to " + name + (active ? ", in use" : ", not in use"));
        }
        list.change(name, active, userId(), clock.instant());
        list = save(list);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.PRICE_LIST, id, "Changed price list " + name)
                .before(values(nameBefore, activeBefore)).after(values(name, active)));
        return mapper.toResponse(list, rates.countByTenantIdAndPriceListId(tenantId, id));
    }

    @Transactional(readOnly = true)
    public PriceRatePageResponse rates(UUID id, String q, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        if (!lists.existsByTenantIdAndId(tenantId, id)) {
            throw PricingErrors.priceListNotFound();
        }
        String pattern = q == null || q.isBlank() ? "%" : SearchText.contains(q.trim());
        long total = rates.countLines(tenantId, id, pattern);
        return new PriceRatePageResponse(rates.findLines(tenantId, id, pattern, (long) page * size, size).stream()
                .map(mapper::toRate).toList(), page, size, total, (int) ((total + size - 1) / size));
    }

    /** The list is locked first, so two people adding the same medicine at once take turns. */
    @Transactional
    public void setRate(UUID id, UUID itemId, PriceRateRequest request) {
        UUID tenantId = TenantContext.requireTenantId();
        PriceList list = lists.findForUpdate(tenantId, id).orElseThrow(PricingErrors::priceListNotFound);
        String s = request.rate() == null ? "" : request.rate().trim();
        if (!RATE.matcher(s).matches() || new BigDecimal(s).signum() <= 0) {
            throw PricingErrors.invalid("PRICING_RATE_INVALID", "Enter a rate above zero, with up to 4 decimals.", "rate");
        }
        ItemLabel item = names.items(tenantId, List.of(itemId)).get(itemId);
        if (item == null) {
            throw PricingErrors.itemNotFound();
        }
        BigDecimal rate = new BigDecimal(s);
        PriceListItem line = rates.findByTenantIdAndPriceListIdAndItemId(tenantId, id, itemId).orElse(null);
        BigDecimal old = line == null ? null : line.getRate();
        if (old != null && old.compareTo(rate) == 0) {
            return;
        }
        approvals.requireSecondPerson("SETTING_PRICE", "RATE|" + id + "|" + itemId + "|" + show(old) + "|" + show(rate),
                list.getName() + ": rate of " + item.getName() + " from " + show(old) + " to " + show(rate));
        if (line == null) {
            line = new PriceListItem(list, itemId, rate, userId(), clock.instant());
        } else {
            line.change(rate, userId(), clock.instant());
        }
        rates.saveAndFlush(line);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.PRICE_LIST, id, "Set a rate on " + list.getName())
                .before(rateValues(itemId, old)).after(rateValues(itemId, rate)));
    }

    @Transactional
    public void removeRate(UUID id, UUID itemId) {
        UUID tenantId = TenantContext.requireTenantId();
        PriceList list = lists.findForUpdate(tenantId, id).orElseThrow(PricingErrors::priceListNotFound);
        PriceListItem line = rates.findByTenantIdAndPriceListIdAndItemId(tenantId, id, itemId).orElse(null);
        if (line == null) {
            return;
        }
        BigDecimal old = line.getRate();
        approvals.requireSecondPerson("SETTING_PRICE", "RATE|" + id + "|" + itemId + "|" + show(old) + "|none",
                list.getName() + ": remove the rate of " + names.items(tenantId, List.of(itemId)).get(itemId).getName()
                        + " (" + show(old) + ")");
        rates.delete(line);
        rates.flush();
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.PRICE_LIST, id,
                "Removed a rate from " + list.getName()).before(rateValues(itemId, old)).after(rateValues(itemId, null)));
    }

    @Override
    @Transactional(readOnly = true)
    public List<PriceListRef> all(UUID tenantId) {
        return lists.findInOrder(tenantId).stream().map(l -> new PriceListRef(l.getId(), l.getName(), l.isActive()))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<String> name(UUID tenantId, UUID priceListId) {
        return lists.findByTenantIdAndId(tenantId, priceListId).filter(PriceList::isActive).map(PriceList::getName);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<BigDecimal> rate(UUID tenantId, UUID priceListId, UUID itemId) {
        return rates.findActiveRate(tenantId, priceListId, itemId);
    }

    /** Writes at once, so a name that is taken is answered here. */
    private PriceList save(PriceList list) {
        try {
            return lists.saveAndFlush(list);
        } catch (DataIntegrityViolationException e) {
            if (PricingErrors.brokeRule(e, NAME_INDEX)) {
                throw new MarunthagamException(ErrorKind.CONFLICT, "PRICING_PRICE_LIST_NAME_TAKEN",
                        "You already have a price list with this name.").setProperty("field", "name");
            }
            throw e;
        }
    }

    private static UUID userId() {
        return TenantContext.userId().orElse(null);
    }

    private static String show(BigDecimal rate) {
        return rate == null ? "none" : rate.stripTrailingZeros().toPlainString();
    }

    private static String name(String raw) {
        String name = raw == null ? "" : SearchText.tidy(raw);
        if (name.isEmpty() || name.length() > 80 || CONTROL.matcher(name).find()) {
            throw PricingErrors.invalid("PRICING_PRICE_LIST_NAME_INVALID", "Enter a name of up to 80 characters.", "name");
        }
        return name;
    }

    private static Map<String, Object> values(String name, boolean active) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", name);
        m.put("active", active);
        return m;
    }

    private Map<String, Object> rateValues(UUID itemId, BigDecimal rate) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("itemId", itemId.toString());
        m.put("rate", mapper.rate(rate));
        return m;
    }
}

package com.setupsworks.marunthagam.modules.sales.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade;
import com.setupsworks.marunthagam.modules.inventory.api.ItemRateFacts;
import com.setupsworks.marunthagam.modules.party.api.CustomerLookup;
import com.setupsworks.marunthagam.modules.party.api.CustomerPriceList;
import com.setupsworks.marunthagam.modules.pricing.api.PriceListRates;
import com.setupsworks.marunthagam.modules.pricing.api.PriceRules;
import com.setupsworks.marunthagam.modules.sales.dto.response.DistributorRateResponse;
import com.setupsworks.marunthagam.modules.sales.mapper.SalesText;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The rate and company discount a customer gets for a medicine (PRC-02, PRC-03, PRC-11), worked out in one place for the sales order and the distributor pricing page:
 * the customer's price list gives an explicit rate (source LIST), else the list's most specific margin rule works one out from the latest MRP or cost (MARGIN_RULE),
 * else there is no rate (NONE); the manufacturer's company discount for the customer's rate level applies on top as a default line discount. The sales
 * order screen asks for it too, under its own permission.
 */
@Service
public class DistributorRateService {

    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    private final CustomerLookup customers;
    private final CustomerPriceList customerPriceLists;
    private final PriceListRates listRates;
    private final PriceRules rules;
    private final ItemRateFacts itemFacts;
    private final CatalogFacade catalog;
    private final Clock clock;

    DistributorRateService(CustomerLookup customers, CustomerPriceList customerPriceLists, PriceListRates listRates, PriceRules rules, ItemRateFacts itemFacts, CatalogFacade catalog, Clock clock) {
        this.customers = customers;
        this.customerPriceLists = customerPriceLists;
        this.listRates = listRates;
        this.rules = rules;
        this.itemFacts = itemFacts;
        this.catalog = catalog;
        this.clock = clock;
    }

    /** For the pricing page: checks the customer and the medicine exist, then resolves. */
    @Transactional(readOnly = true)
    public DistributorRateResponse check(UUID customerId, UUID itemId) {
        UUID tenantId = TenantContext.requireTenantId();
        if (customerId == null || customers.find(tenantId, customerId).isEmpty()) {
            throw new MarunthagamException(ErrorKind.NOT_FOUND, "PRICING_CUSTOMER_NOT_FOUND", "This customer doesn't exist.");
        }
        if (itemId == null || catalog.findItem(itemId).isEmpty()) {
            throw new MarunthagamException(ErrorKind.NOT_FOUND, "PRICING_ITEM_NOT_FOUND", "This medicine doesn't exist.");
        }
        return resolve(tenantId, customerId, itemId);
    }

    /** The name of the customer's price list; null without one. No permission check: the caller has its own. */
    @Transactional(readOnly = true)
    public String priceListName(UUID tenantId, UUID customerId) {
        return customerPriceLists.priceListOf(tenantId, customerId).flatMap(l -> listRates.name(tenantId, l)).orElse(null);
    }

    /** No permission check: the caller has its own. */
    @Transactional(readOnly = true)
    public DistributorRateResponse resolve(UUID tenantId, UUID customerId, UUID itemId) {
        UUID list = customerPriceLists.priceListOf(tenantId, customerId).orElse(null);
        UUID manufacturer = catalog.manufacturerOf(itemId).orElse(null);
        Optional<ItemRateFacts.Facts> facts = itemFacts.latest(tenantId, itemId);
        BigDecimal mrp = facts.map(ItemRateFacts.Facts::mrp).orElse(null);
        BigDecimal cost = facts.map(ItemRateFacts.Facts::landedCost).orElse(null);
        String source = "NONE";
        String description = null;
        BigDecimal rate = null;
        if (list != null) {
            rate = listRates.rate(tenantId, list, itemId).orElse(null);
            if (rate != null) {
                source = "LIST";
            } else {
                var rule = rules.ruleRate(tenantId, list, itemId, manufacturer, mrp, cost).orElse(null);
                if (rule != null) {
                    rate = rule.rate();
                    source = "MARGIN_RULE";
                    description = rule.description();
                }
            }
        }
        LocalDate today = LocalDate.now(clock.withZone(INDIA));
        BigDecimal discount = manufacturer == null ? null : rules.companyDiscountPct(tenantId, list, manufacturer, today).orElse(null);
        return new DistributorRateResponse(source, description, list == null ? null : listRates.name(tenantId, list).orElse(null), SalesText.plain(rate), SalesText.plain(mrp), SalesText.plain(cost),
                manufacturer == null ? null : catalog.manufacturerName(manufacturer).orElse(null), SalesText.plain(discount));
    }
}

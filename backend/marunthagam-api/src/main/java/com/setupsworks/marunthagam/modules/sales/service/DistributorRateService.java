package com.setupsworks.marunthagam.modules.sales.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade;
import com.setupsworks.marunthagam.modules.inventory.api.ItemRateFacts;
import com.setupsworks.marunthagam.modules.party.api.CustomerLookup;
import com.setupsworks.marunthagam.modules.party.api.CustomerPriceList;
import com.setupsworks.marunthagam.modules.pricing.api.PriceListRates;
import com.setupsworks.marunthagam.modules.pricing.api.PriceRules;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The rate and company discount a customer gets for a medicine (PRC-02, PRC-03, PRC-11), worked out in one place for the sales order and the distributor pricing page:
 * the customer's price list gives an explicit rate (source LIST), else the list's most specific margin rule works one out from the latest MRP or cost (MARGIN_RULE),
 * else there is no rate (NONE); the manufacturer's company discount for the customer's rate level applies on top as a default line discount. Needs pricing.rule.view
 * (the page) or is called by the sales order screen under its own permission.
 */
@Service
public class DistributorRateService {

    public static final String VIEW = "pricing.rule.view";
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    @Schema(name = "DistributorRate")
    public record Result(String source, String ruleDescription, String priceListName, String rate, String mrp, String cost, String manufacturerName, String companyDiscountPct) {
    }

    private final CustomerLookup customers;
    private final CustomerPriceList customerPriceLists;
    private final PriceListRates listRates;
    private final PriceRules rules;
    private final ItemRateFacts itemFacts;
    private final CatalogFacade catalog;
    private final PermissionChecker permissions;
    private final Clock clock;

    DistributorRateService(CustomerLookup customers, CustomerPriceList customerPriceLists, PriceListRates listRates, PriceRules rules, ItemRateFacts itemFacts, CatalogFacade catalog, PermissionChecker permissions, Clock clock) {
        this.customers = customers;
        this.customerPriceLists = customerPriceLists;
        this.listRates = listRates;
        this.rules = rules;
        this.itemFacts = itemFacts;
        this.catalog = catalog;
        this.permissions = permissions;
        this.clock = clock;
    }

    /** For the pricing page: checks the customer and the medicine exist, then resolves. */
    @Transactional(readOnly = true)
    public Result check(UUID customerId, UUID itemId) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        if (customerId == null || customers.find(tenantId, customerId).isEmpty()) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "PRICING_CUSTOMER_NOT_FOUND", "This customer doesn't exist.");
        }
        if (itemId == null || catalog.findItem(itemId).isEmpty()) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "PRICING_ITEM_NOT_FOUND", "This medicine doesn't exist.");
        }
        return resolve(tenantId, customerId, itemId);
    }

    /** No permission check: the caller has its own. */
    @Transactional(readOnly = true)
    public Result resolve(UUID tenantId, UUID customerId, UUID itemId) {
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
        return new Result(source, description, list == null ? null : listRates.name(tenantId, list).orElse(null), plain(rate), plain(mrp), plain(cost),
                manufacturer == null ? null : catalog.manufacturerName(manufacturer).orElse(null), discount == null ? null : discount.stripTrailingZeros().toPlainString());
    }

    private static String plain(BigDecimal v) {
        return v == null ? null : v.stripTrailingZeros().toPlainString();
    }
}

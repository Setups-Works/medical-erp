package com.setupsworks.marunthagam.modules.catalog.service;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemDefaultsStore.Defaults;

import org.springframework.http.HttpStatus;

/** The checks on a new medicine's price and stock defaults (PRC-12, PRC-13, CAT-27). Percentages are decimal text. */
public final class ItemDefaultsRules {

    static final int MAX_SUPPLIERS = 5;
    private static final Pattern PERCENT = Pattern.compile("^\\d{1,4}(\\.\\d{1,2})?$");
    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final BigDecimal THOUSAND = new BigDecimal("1000");

    /** As typed; a blank percentage is not set. */
    public record Typed(String purchaseDiscountPct, String saleDiscountPct, String maxDiscountPct, String minMarkupPct,
            String maxMarkupPct, String commissionPct, Integer leadTimeDays, List<UUID> preferredSupplierIds,
            UUID defaultInWarehouseId, UUID defaultOutWarehouseId) {
    }

    private ItemDefaultsRules() {
    }

    /** The values to store, or null when nothing was given. */
    static Defaults check(Typed t) {
        if (t == null) {
            return null;
        }
        List<UUID> suppliers = t.preferredSupplierIds() == null ? List.of() : t.preferredSupplierIds();
        if (suppliers.size() > MAX_SUPPLIERS || suppliers.stream().anyMatch(java.util.Objects::isNull)
                || new HashSet<>(suppliers).size() != suppliers.size()) {
            throw bad("CATALOG_PREFERRED_SUPPLIER_INVALID", "Choose up to 5 different suppliers.");
        }
        BigDecimal purchase = percent(t.purchaseDiscountPct(), HUNDRED, "Purchase discount");
        BigDecimal sale = percent(t.saleDiscountPct(), HUNDRED, "Sale discount");
        BigDecimal max = percent(t.maxDiscountPct(), HUNDRED, "Maximum discount");
        BigDecimal low = percent(t.minMarkupPct(), THOUSAND, "Minimum mark-up");
        BigDecimal high = percent(t.maxMarkupPct(), THOUSAND, "Maximum mark-up");
        BigDecimal commission = percent(t.commissionPct(), HUNDRED, "Commission");
        if (sale != null && max != null && sale.compareTo(max) > 0) {
            throw bad("CATALOG_DISCOUNT_ORDER_INVALID", "The usual sale discount can't be above the maximum discount.");
        }
        if (low != null && high != null && low.compareTo(high) > 0) {
            throw bad("CATALOG_MARKUP_ORDER_INVALID", "The minimum mark-up can't be above the maximum.");
        }
        Integer lead = t.leadTimeDays();
        if (lead != null && (lead < 0 || lead > 365)) {
            throw bad("CATALOG_LEAD_TIME_INVALID", "Enter a lead time from 0 to 365 days.");
        }
        return new Defaults(purchase, sale, max, low, high, commission, lead, List.copyOf(suppliers),
                t.defaultInWarehouseId(), t.defaultOutWarehouseId());
    }

    private static BigDecimal percent(String text, BigDecimal max, String what) {
        String s = text == null ? "" : text.trim();
        if (s.isEmpty()) {
            return null;
        }
        if (!PERCENT.matcher(s).matches() || new BigDecimal(s).compareTo(max) > 0) {
            throw bad("CATALOG_PERCENT_INVALID",
                    what + " must be from 0 to " + max.toPlainString() + ", with up to 2 decimals.");
        }
        return new BigDecimal(s);
    }

    private static MarunthagamException bad(String code, String message) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, code, message);
    }
}

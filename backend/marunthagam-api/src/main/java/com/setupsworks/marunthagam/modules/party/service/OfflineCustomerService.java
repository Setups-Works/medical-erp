package com.setupsworks.marunthagam.modules.party.service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.money.CreditRules;
import com.setupsworks.marunthagam.modules.party.api.CustomerDues;
import com.setupsworks.marunthagam.modules.party.api.OfflineCustomers;
import com.setupsworks.marunthagam.modules.party.api.PartyDiscounts;
import com.setupsworks.marunthagam.modules.party.repository.OfflineCustomerStore;
import com.setupsworks.marunthagam.modules.party.repository.OfflineCustomerStore.Row;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link OfflineCustomers}: the same credit rules as {@link CreditOverrideService} at billing, worked out ahead. */
@Service
class OfflineCustomerService implements OfflineCustomers {

    private static final CustomerDues.Dues NOTHING = new CustomerDues.Dues(BigDecimal.ZERO, BigDecimal.ZERO, 0, null, null);

    private final OfflineCustomerStore store;
    private final CustomerDues dues;
    private final PartyDiscounts discounts;
    private final SettingsFacade settings;

    OfflineCustomerService(OfflineCustomerStore store, CustomerDues dues, PartyDiscounts discounts, SettingsFacade settings) {
        this.store = store;
        this.dues = dues;
        this.discounts = discounts;
        this.settings = settings;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Customer> list(UUID tenantId, int limit) {
        List<Row> rows = store.active(tenantId, limit);
        boolean blockOverdue = settings.flag("credit.block_on_overdue");
        boolean caps = settings.flag("pricing.discount_caps_enabled");
        // The books are only read when somebody has a rule to hold them to.
        Map<UUID, CustomerDues.Dues> owed = rows.stream().anyMatch(r -> ruled(r, blockOverdue)) ? dues.ofAll(tenantId) : Map.of();
        return rows.stream().map(r -> new Customer(r.id(), r.name(), r.phone(),
                r.gstin() != null && r.gstin().length() > 2 ? r.gstin().substring(0, 2) : r.stateCode(),
                ruled(r, blockOverdue) ? left(r, owed.getOrDefault(r.id(), NOTHING), blockOverdue) : null,
                caps ? discounts.of(tenantId, r.id()).map(PartyDiscounts.Defaults::maxDiscountPct).orElse(null) : null)).toList();
    }

    private static boolean ruled(Row r, boolean blockOverdue) {
        return r.terms().limit() != null || r.maxOpenBills() != null || r.maxBillAgeDays() != null
                || blockOverdue && r.terms().days() != null;
    }

    private static BigDecimal left(Row r, CustomerDues.Dues d, boolean blockOverdue) {
        boolean stopped = !CreditRules.breaches(r.terms().limit(), d.outstanding(), blockOverdue && r.terms().days() != null,
                d.overdue(), r.maxOpenBills(), d.openBills(), r.maxBillAgeDays(), d.oldestBillDays()).isEmpty();
        return stopped ? BigDecimal.ZERO : r.terms().limit() == null ? null : r.terms().limit().subtract(d.outstanding());
    }
}

package com.setupsworks.marunthagam.modules.sales.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.setupsworks.marunthagam.modules.party.api.OfflineCustomers;
import com.setupsworks.marunthagam.modules.sales.api.DispensingFacts;
import com.setupsworks.marunthagam.modules.sales.api.ReturnableBills;
import com.setupsworks.marunthagam.modules.sales.repository.PosBillStore;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * What a computer keeps beside its medicines so that it can give numbers, sell on credit and take goods back while it is cut
 * off (POS-15, ADR-0034). Customers and bills only go to somebody who may see them. Sent only to an app that asks for it,
 * and each list again only when it changed.
 */
@Service
class OfflineExtrasService {

    private static final String SEE_CUSTOMERS = "party.customer.view";
    private static final List<String> NUMBERED = List.of("INV", "CN");
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    /** {@code creditLeft} null: no limit. {@code maxDiscountPct} null: no cap of their own. */
    @Schema(name = "OfflineCustomer")
    record Customer(UUID id, String name, String phone, String creditLeft, String maxDiscountPct) {
    }

    /**
     * {@code credit}: the credit payment mode, when the business uses it and the person may see customers.
     * A list is null when the computer already holds it (same hash) and also when the person may not have it (hash "").
     */
    @Schema(name = "OfflineExtras")
    record Extras(List<NumberSeriesFacade.DeviceSeries> series, List<Customer> customers, String customersHash,
            OfflineCatalogueService.Option credit, ReturnableBills.Recent returns, String returnsHash) {
    }

    /** The hashes the computer holds; empty text for nothing yet. */
    record Held(String customersHash, String returnsHash) {
    }

    private final NumberSeriesFacade numbers;
    private final OfflineCustomers customers;
    private final ReturnableBills bills;
    private final DispensingFacts facts;
    private final PosBillStore store;
    private final SettingsFacade settings;
    private final PermissionChecker permissions;
    private final Clock clock;
    private final int maxCustomers;
    private final int returnDays;
    private final int maxBills;

    OfflineExtrasService(NumberSeriesFacade numbers, OfflineCustomers customers, ReturnableBills bills, DispensingFacts facts,
            PosBillStore store, SettingsFacade settings, PermissionChecker permissions, Clock clock,
            @Value("${meno.sync.offline-max-customers:5000}") int maxCustomers,
            @Value("${meno.sync.offline-return-days:7}") int returnDays,
            @Value("${meno.sync.offline-max-return-bills:500}") int maxBills) {
        this.numbers = numbers;
        this.customers = customers;
        this.bills = bills;
        this.facts = facts;
        this.store = store;
        this.settings = settings;
        this.permissions = permissions;
        this.clock = clock;
        this.maxCustomers = maxCustomers;
        this.returnDays = returnDays;
        this.maxBills = maxBills;
    }

    @Transactional
    Extras extras(UUID deviceId, UUID branchId, int maxAgeHours, OfflineCatalogueService.Option credit, Held held,
            java.util.function.Function<Object, String> hash) {
        UUID tenantId = TenantContext.requireTenantId();
        LocalDate today = LocalDate.ofInstant(clock.instant(), INDIA);
        List<NumberSeriesFacade.DeviceSeries> series = deviceId == null ? List.of()
                : numbers.forDevice(branchId, deviceId, NUMBERED, today, today.plusDays((maxAgeHours + 23) / 24));
        List<Customer> people = permissions.has(SEE_CUSTOMERS) ? customers(tenantId, branchId) : null;
        String peopleHash = people == null ? "" : hash.apply(people);
        ReturnableBills.Recent recent = bills.recent(branchId, today.minusDays(returnDays), maxBills).orElse(null);
        String recentHash = recent == null ? "" : hash.apply(recent);
        return new Extras(series, peopleHash.equals(held.customersHash()) ? null : people, peopleHash,
                people == null ? null : credit,
                recentHash.equals(held.returnsHash()) ? null : recent, recentHash);
    }

    /**
     * Left out: customers with a health record (the medicines must be checked against it), and those of another state when
     * the business charges GST by the customer's state (the counter only works out GST within the state).
     */
    private List<Customer> customers(UUID tenantId, UUID branchId) {
        Set<UUID> health = "OFF".equals(settings.option("compliance.safety_warnings")) ? Set.of() : facts.withHealthRecord(tenantId);
        String shop = "CUSTOMER_STATE".equals(settings.option("billing.counter_place_of_supply")) ? store.stateOf(tenantId, branchId).orElse(null) : null;
        return customers.list(tenantId, maxCustomers).stream()
                .filter(c -> !health.contains(c.id()))
                .filter(c -> shop == null || c.stateCode() == null || c.stateCode().equals(shop))
                .sorted(java.util.Comparator.comparing(OfflineCustomers.Customer::name, String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(OfflineCustomers.Customer::id))
                .map(c -> new Customer(c.id(), c.name(), c.phone(), PosBillService.plain(c.creditLeft()), PosBillService.plain(c.maxDiscountPct())))
                .toList();
    }
}

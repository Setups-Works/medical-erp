package com.setupsworks.marunthagam.modules.sales.service;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.catalog.api.UnknownBarcode;
import com.setupsworks.marunthagam.modules.party.api.CustomerLookup;
import com.setupsworks.marunthagam.modules.sales.api.DispensingFacts;
import com.setupsworks.marunthagam.modules.sales.api.DispensingFacts.DoctorRef;
import com.setupsworks.marunthagam.modules.sales.api.DispensingFacts.Safety;
import com.setupsworks.marunthagam.modules.sales.repository.PosBillStore;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * What the counter looks up around a bill: the doctor, safety warnings, an unknown barcode and walk-ins who keep coming.
 * Not transactional: some of these ask a slow provider, which must not hold a database connection.
 */
@Service
public class PosCounterService {

    private static final int DOCTORS = 10;
    private static final int REPEATS = 50;

    private final DispensingFacts facts;
    private final UnknownBarcode barcodes;
    private final CustomerLookup customers;
    private final PosBillService bills;
    private final PosBillStore store;
    private final SettingsFacade settings;
    private final PermissionChecker permissions;

    PosCounterService(DispensingFacts facts, UnknownBarcode barcodes, CustomerLookup customers, PosBillService bills,
            PosBillStore store, SettingsFacade settings, PermissionChecker permissions) {
        this.facts = facts;
        this.barcodes = barcodes;
        this.customers = customers;
        this.bills = bills;
        this.store = store;
        this.settings = settings;
        this.permissions = permissions;
    }

    public record PosDoctors(List<DoctorRef> items) {
    }

    public record PosRepeatWalkIn(String mobile, String name, long visits, java.time.LocalDate lastVisit, String total) {
    }

    public record PosRepeatWalkIns(List<PosRepeatWalkIn> items) {
    }

    public PosDoctors doctors(String q) {
        permissions.require(PosBillService.CREATE);
        String text = q == null || q.isBlank() ? null : q.strip();
        return new PosDoctors(facts.doctors(TenantContext.requireTenantId(), text, DOCTORS));
    }

    public Safety safety(UUID partyId, List<UUID> itemIds) {
        permissions.require(PosBillService.CREATE);
        if (PosBillService.SAFETY_OFF.equals(settings.option("compliance.safety_warnings"))) {
            return new Safety(List.of(), false);
        }
        UUID tenantId = TenantContext.requireTenantId();
        if (partyId != null && customers.find(tenantId, partyId).isEmpty()) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "SALES_POS_CUSTOMER_NOT_FOUND", "This customer doesn't exist.");
        }
        return facts.safety(tenantId, partyId, itemIds, false);
    }

    public UnknownBarcode.Found unknownBarcode(String code) {
        permissions.require(PosBillService.CREATE);
        return barcodes.lookUp(TenantContext.requireTenantId(), code.strip());
    }

    public PosRepeatWalkIns repeatWalkIns() {
        permissions.require(PosBillService.CREATE);
        UUID tenantId = TenantContext.requireTenantId();
        List<UUID> branches = bills.usableBranches(tenantId).stream().map(BranchSummary::id).toList();
        return new PosRepeatWalkIns(store.repeatWalkIns(tenantId, branches, REPEATS).stream()
                .map(r -> new PosRepeatWalkIn(r.mobile(), r.name(), r.visits(), r.lastVisit(), PosBillService.amount(r.total())))
                .toList());
    }
}

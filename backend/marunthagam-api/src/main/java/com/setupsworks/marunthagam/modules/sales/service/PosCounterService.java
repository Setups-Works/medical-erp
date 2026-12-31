package com.setupsworks.marunthagam.modules.sales.service;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.catalog.api.UnknownBarcode;
import com.setupsworks.marunthagam.modules.party.api.CustomerLookup;
import com.setupsworks.marunthagam.modules.sales.api.DispensingFacts;
import com.setupsworks.marunthagam.modules.sales.api.DispensingFacts.Safety;
import com.setupsworks.marunthagam.modules.sales.dto.request.PosSafetyRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.PosDoctorsResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.PosRepeatWalkInsResponse;
import com.setupsworks.marunthagam.modules.sales.mapper.PosBillMapper;
import com.setupsworks.marunthagam.modules.sales.repository.SalesInvoiceRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.TenantContext;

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
    private final SalesInvoiceRepository invoices;
    private final PosBillMapper mapper;
    private final SettingsFacade settings;

    PosCounterService(DispensingFacts facts, UnknownBarcode barcodes, CustomerLookup customers, PosBillService bills,
            SalesInvoiceRepository invoices, PosBillMapper mapper, SettingsFacade settings) {
        this.facts = facts;
        this.barcodes = barcodes;
        this.customers = customers;
        this.bills = bills;
        this.invoices = invoices;
        this.mapper = mapper;
        this.settings = settings;
    }

    public PosDoctorsResponse doctors(String q) {
        String text = q == null || q.isBlank() ? null : q.strip();
        return new PosDoctorsResponse(facts.doctors(TenantContext.requireTenantId(), text, DOCTORS));
    }

    public Safety safety(PosSafetyRequest in) {
        if (PosBillService.SAFETY_OFF.equals(settings.option("compliance.safety_warnings"))) {
            return new Safety(List.of(), false);
        }
        UUID tenantId = TenantContext.requireTenantId();
        if (in.partyId() != null && customers.find(tenantId, in.partyId()).isEmpty()) {
            throw new MarunthagamException(ErrorKind.NOT_FOUND, "SALES_POS_CUSTOMER_NOT_FOUND", "This customer doesn't exist.");
        }
        return facts.safety(tenantId, in.partyId(), in.itemIds(), false);
    }

    public UnknownBarcode.Found unknownBarcode(String code) {
        return barcodes.lookUp(TenantContext.requireTenantId(), code.strip());
    }

    public PosRepeatWalkInsResponse repeatWalkIns() {
        UUID tenantId = TenantContext.requireTenantId();
        List<UUID> branches = bills.usableBranches(tenantId).stream().map(BranchSummary::id).toList();
        return new PosRepeatWalkInsResponse(branches.isEmpty() ? List.of()
                : invoices.findRepeatWalkIns(tenantId, branches, REPEATS).stream().map(mapper::toRepeatWalkIn).toList());
    }
}

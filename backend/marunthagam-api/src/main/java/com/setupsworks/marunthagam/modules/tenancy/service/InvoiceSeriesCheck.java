package com.setupsworks.marunthagam.modules.tenancy.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.tenancy.api.GoLiveCheck;
import com.setupsworks.marunthagam.modules.tenancy.repository.NumberSeriesStore;

import org.springframework.stereotype.Component;

/** Go-live readiness: without a sales invoice series a branch can't post its first bill, so every branch needs one this year. */
@Component
class InvoiceSeriesCheck implements GoLiveCheck {

    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    private final NumberSeriesStore series;
    private final Clock clock;

    InvoiceSeriesCheck(NumberSeriesStore series, Clock clock) {
        this.series = series;
        this.clock = clock;
    }

    @Override
    public String code() {
        return "INVOICE_SERIES";
    }

    @Override
    public boolean passed(UUID tenantId) {
        return series.everyBranchHas(tenantId, "INV", LocalDate.now(clock.withZone(INDIA)));
    }

    @Override
    public String failMessage() {
        return "Create the bill numbers for every branch.";
    }
}

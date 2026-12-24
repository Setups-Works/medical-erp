package com.setupsworks.marunthagam.modules.taxation.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** A reverse-charge self-invoice was posted, or cancelled ({@code cancelled}), in the publisher's transaction. */
public record RcmPosted(UUID tenantId, UUID branchId, UUID supplyId, String docNo, LocalDate docDate, BigDecimal cgst,
        BigDecimal sgst, BigDecimal igst, boolean cancelled, boolean inputCredit) {
}

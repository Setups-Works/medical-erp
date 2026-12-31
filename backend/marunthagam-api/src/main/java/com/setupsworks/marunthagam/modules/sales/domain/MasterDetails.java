package com.setupsworks.marunthagam.modules.sales.domain;

import java.math.BigDecimal;

/** What a document master holds, tidied and checked by the service. Fields a kind doesn't carry stay null. */
public record MasterDetails(String code, String name, String mobile, String email, BigDecimal commissionPercent,
        String gstin, String body, boolean active, String pan) {
}

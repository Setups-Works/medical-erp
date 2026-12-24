package com.setupsworks.marunthagam.modules.sales.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Sales order limits that are configuration, not code (VALIDATION_AND_BUSINESS_RULES.md). ⚠ 200 lines is mine. */
@ConfigurationProperties("meno.sales.order")
public record SalesOrderProperties(@DefaultValue("200") int maxLines,
        /** WHS-01: the order sources that mean a retailer asked from outside (the Retailer orders inbox shows these). Builder's choice: phone and WhatsApp. */
        @DefaultValue({ "PHONE", "WHATSAPP", "MENO", "PORTAL" }) java.util.List<String> incomingSources) {
}

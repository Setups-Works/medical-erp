package com.setupsworks.meno.modules.purchase.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Goods received note limits that are configuration, not code (VALIDATION_AND_BUSINESS_RULES.md). ⚠ 200 lines is mine. */
@ConfigurationProperties("meno.purchase.grn")
public record GoodsReceiptProperties(@DefaultValue("200") int maxLines) {
}

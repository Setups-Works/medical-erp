package com.setupsworks.marunthagam.modules.returns.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Purchase return limits that are configuration, not code. ⚠ 200 lines is mine. */
@ConfigurationProperties("meno.returns.purchase")
public record PurchaseReturnProperties(@DefaultValue("200") int maxLines) {
}

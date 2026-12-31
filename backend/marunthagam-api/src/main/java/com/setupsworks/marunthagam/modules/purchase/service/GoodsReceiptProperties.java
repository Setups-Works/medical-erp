package com.setupsworks.marunthagam.modules.purchase.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Goods received note limits that are configuration, not code. ⚠ 200 lines and 20 orders are builder's choices. */
@ConfigurationProperties("meno.purchase.grn")
public record GoodsReceiptProperties(@DefaultValue("200") int maxLines, @DefaultValue("20") int maxOrders) {
}

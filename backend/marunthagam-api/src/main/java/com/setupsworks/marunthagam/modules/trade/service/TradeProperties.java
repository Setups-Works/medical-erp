package com.setupsworks.marunthagam.modules.trade.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** {@code meno.trade.*}: how long an invite code works, the lines of one order and the results of one search. */
@ConfigurationProperties("meno.trade")
public record TradeProperties(@DefaultValue("7") int inviteDays, @DefaultValue("200") int maxLines,
        @DefaultValue("20") int searchLimit) {
}

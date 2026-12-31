package com.setupsworks.marunthagam.modules.assistant.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** AIA-10 limits and retention; builder's starting values, all configurable. */
@ConfigurationProperties("meno.assistant")
public record AssistantProperties(@DefaultValue("50") int defaultDailyQuota, @DefaultValue("10") int tenantPerMinute, @DefaultValue("3") int maxToolRounds,
        @DefaultValue("6") int historyMessages, @DefaultValue("90") int retentionDays, @DefaultValue("20000") int maxRedactedNames) {
}

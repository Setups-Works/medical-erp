package com.setupsworks.marunthagam.modules.sales.service;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** {@code meno.gsp.*}. {@code cancelWindow} is how long the portal takes a cancellation (R-77). {@code allowInsecure} is for local development and tests only. */
@ConfigurationProperties("meno.gsp")
record GspProperties(@DefaultValue("PT15S") Duration timeout, @DefaultValue("false") boolean allowInsecure, @DefaultValue("PT24H") Duration cancelWindow) {
}

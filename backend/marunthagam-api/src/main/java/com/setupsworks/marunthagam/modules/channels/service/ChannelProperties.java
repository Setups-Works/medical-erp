package com.setupsworks.marunthagam.modules.channels.service;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Limits of online orders; plain http for the stock address only in tests. */
@ConfigurationProperties("meno.channels")
public record ChannelProperties(@DefaultValue("PT10S") Duration timeout, @DefaultValue("false") boolean allowInsecure,
        @DefaultValue("5242880") long maxPrescriptionBytes, @DefaultValue("50") int maxLines) {
}

package com.setupsworks.marunthagam.modules.sales.service;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * DLV-02. The token is appended to the link bases. {@code linkTtl}: the longest a customer link works;
 * {@code closedAfter}: how long it still works once the order is finished; {@code locationMaxAge}: an older position is
 * not shown; {@code refresh}: how often both pages call. {@code mapLink} holds {@code {lat}} and {@code {lng}}.
 */
@ConfigurationProperties("meno.sales.delivery-tracking")
public record DeliveryTrackingProperties(@DefaultValue("http://localhost:3000/track/?t=") String customerLinkBase,
        @DefaultValue("http://localhost:3000/track/rider/?t=") String riderLinkBase, @DefaultValue("14d") Duration linkTtl,
        @DefaultValue("24h") Duration closedAfter, @DefaultValue("5m") Duration locationMaxAge,
        @DefaultValue("20s") Duration refresh,
        @DefaultValue("https://www.openstreetmap.org/?mlat={lat}&mlon={lng}#map=16/{lat}/{lng}") String mapLink) {
}

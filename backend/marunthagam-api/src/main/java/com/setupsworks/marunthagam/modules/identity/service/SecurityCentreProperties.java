package com.setupsworks.marunthagam.modules.identity.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Thresholds of the security score (SEC-12; rule 13: configuration). Builder's choices, confidence C: 90 days without sign-in is stale, more than 3 people who can manage users is many, a week of events. */
@ConfigurationProperties("meno.identity.security-centre")
public record SecurityCentreProperties(@DefaultValue("90") int staleDays, @DefaultValue("3") int maxAdmins, @DefaultValue("7") int eventDays, @DefaultValue("25") int pageSize, @DefaultValue("100") int maxPageSize,
        @DefaultValue("identity.user.manage") String adminPermission) {

    public SecurityCentreProperties {
        if (staleDays < 1 || maxAdmins < 1 || eventDays < 1 || pageSize < 1 || maxPageSize < pageSize || adminPermission.isBlank()) {
            throw new IllegalArgumentException("meno.identity.security-centre: every limit must be positive");
        }
    }
}

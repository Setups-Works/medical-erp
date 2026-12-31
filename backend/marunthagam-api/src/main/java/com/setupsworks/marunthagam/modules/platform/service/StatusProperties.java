package com.setupsworks.marunthagam.modules.platform.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The public status page (ADM-16). Configuration, so the promise changes without a release.
 *
 * @param maintenanceLeadHours planned maintenance must be published at least this many hours before it starts (72)
 * @param bannerHours          the in-app banner announces maintenance that starts within this many hours (72)
 * @param historyDays          how far back the page shows resolved incidents and finished maintenance (90)
 */
@ConfigurationProperties("meno.platform.status")
public record StatusProperties(
        @DefaultValue("72") int maintenanceLeadHours,
        @DefaultValue("72") int bannerHours,
        @DefaultValue("90") int historyDays) {

    public StatusProperties {
        if (maintenanceLeadHours < 1 || maintenanceLeadHours > 720) {
            throw new IllegalArgumentException("meno.platform.status.maintenance-lead-hours must be 1 to 720");
        }
        if (bannerHours < 1 || bannerHours > 720) {
            throw new IllegalArgumentException("meno.platform.status.banner-hours must be 1 to 720");
        }
        if (historyDays < 7 || historyDays > 365) {
            throw new IllegalArgumentException("meno.platform.status.history-days must be 7 to 365");
        }
    }
}

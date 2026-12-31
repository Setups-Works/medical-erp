package com.setupsworks.marunthagam.modules.identity.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Limits of the accountant access (PLT-27; rule 13: configuration). Builder's choice, confidence C: an access lasts 90 days unless chosen otherwise and at most 366 days (a financial year and a day) so it is
 * renewed deliberately; the role code is the one the invitation and the security filter use.
 */
@ConfigurationProperties("meno.identity.accountant-access")
public record AccountantAccessProperties(@DefaultValue("EXTERNAL_ACCOUNTANT") String role, @DefaultValue("90") int defaultDays, @DefaultValue("366") int maxDays, @DefaultValue("25") int pageSize,
        @DefaultValue("100") int maxPageSize) {

    public AccountantAccessProperties {
        if (defaultDays < 1 || maxDays < defaultDays || pageSize < 1 || maxPageSize < pageSize) {
            throw new IllegalArgumentException("meno.identity.accountant-access: days and page sizes must be positive and maxDays >= defaultDays");
        }
    }
}

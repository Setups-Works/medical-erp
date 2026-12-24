package com.setupsworks.marunthagam.modules.compliance.service;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Schedule H / H1 / X register page limits: configuration, not code (rule 13). All builder's choices, Prakalya to confirm
 * (modules/compliance/AGENTS.md). {@code schedules} are the drug-schedule codes this page may show; only codes that are
 * also in the tenant's drug schedule list are offered, so a code the platform list does not have never appears.
 */
@ConfigurationProperties("meno.compliance.register")
public record RegisterProperties(@DefaultValue({ "H", "H1", "X", "NDPS" }) List<String> schedules,
        @DefaultValue("H1") String defaultSchedule, @DefaultValue("PHARMACY_AUDIT") String defaultPurpose,
        @DefaultValue("2") int searchMinChars, @DefaultValue("1096") int maxRangeDays,
        @DefaultValue("25") int defaultPageSize, @DefaultValue("100") int maxPageSize,
        @DefaultValue("5000") int exportMaxRows) {

    public RegisterProperties {
        schedules = schedules == null ? List.of()
                : schedules.stream().map(s -> s.trim().toUpperCase(java.util.Locale.ROOT)).filter(s -> !s.isEmpty()).toList();
        if (searchMinChars < 1 || searchMinChars > 10 || maxRangeDays < 1 || maxRangeDays > 3660
                || maxPageSize < 1 || maxPageSize > 500 || defaultPageSize < 1 || defaultPageSize > maxPageSize
                || exportMaxRows < 1 || exportMaxRows > 100000) {
            throw new IllegalArgumentException("meno.compliance.register: a limit is out of range");
        }
    }
}

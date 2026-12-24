package com.setupsworks.marunthagam.modules.identity.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** {@code meno.identity.training}: the share of questions a person must answer correctly to pass a lesson. */
@ConfigurationProperties("meno.identity.training")
public record TrainingProperties(@DefaultValue("75") int passPercent) {

    public TrainingProperties {
        if (passPercent < 1 || passPercent > 100) {
            throw new IllegalArgumentException("meno.identity.training.pass-percent must be between 1 and 100");
        }
    }

    /** How many of {@code total} questions must be right, rounded up. */
    public int needed(int total) {
        return (total * passPercent + 99) / 100;
    }
}

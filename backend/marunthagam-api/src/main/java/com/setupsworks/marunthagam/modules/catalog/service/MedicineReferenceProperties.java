package com.setupsworks.marunthagam.modules.catalog.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** CAT-24: how many reference lookups one tenant may make a minute (⚠ starting value, Prakalya to confirm). */
@ConfigurationProperties("meno.catalog.medicine-reference")
public record MedicineReferenceProperties(@DefaultValue("60") int lookupsPerMinutePerTenant) {
}

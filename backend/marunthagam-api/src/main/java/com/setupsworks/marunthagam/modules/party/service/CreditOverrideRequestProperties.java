package com.setupsworks.marunthagam.modules.party.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** A credit override granted by an approval runs {@code hours} from the approval (at most {@code meno.credit.override-max-hours}); the builder's choice, configuration (PLT-19). */
@ConfigurationProperties("meno.credit.override-request")
public record CreditOverrideRequestProperties(@DefaultValue("4") int hours) {
}

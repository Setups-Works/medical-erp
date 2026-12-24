package com.setupsworks.marunthagam.modules.integrations.seed;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The bundled medicine list (CAT-10). Used only when {@code meno.integrations.medicine.provider} is {@code seed}.
 * Marunthagam ships no data: {@code file} is a CSV the operator holds the right to use (R-30 / R-46), and {@code dataSource}
 * is the name recorded on every row so a licence question can be traced.
 */
@ConfigurationProperties("meno.integrations.medicine.seed")
public record MedicineSeedProperties(String file, @DefaultValue("unspecified") String dataSource,
        @DefaultValue("1000") int batchSize) {

    public MedicineSeedProperties {
        if (batchSize < 1 || batchSize > 10_000) {
            throw new IllegalArgumentException("meno.integrations.medicine.seed: batch-size must be 1 to 10000");
        }
    }
}

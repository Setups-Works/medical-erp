package com.setupsworks.marunthagam.modules.integrations.drugdb;

import java.time.Clock;

import com.setupsworks.marunthagam.modules.integrations.api.MedicineReference;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.web.client.RestClient;

/** Picks the medicine data adapter from configuration (meno.integrations.medicine.provider). */
@Configuration(proxyBeanMethods = false)
class MedicineReferenceConfig {

    @Bean
    MedicineReference medicineReference(MedicineProviderProperties properties, Clock clock, JdbcTemplate jdbc) {
        return switch (properties.provider()) {
            case "drugdb" -> new DrugDbAdapter(properties, clock, RestClient.builder());
            case "seed" -> new com.setupsworks.marunthagam.modules.integrations.seed.SeedMedicineReference(
                    new NamedParameterJdbcTemplate(jdbc), clock);
            case "none" -> new NoMedicineReference();
            default -> throw new IllegalStateException("Unknown MENO_MEDICINE_PROVIDER: " + properties.provider()
                    + " (use none, drugdb or seed)");
        };
    }

    /** No provider chosen: every lookup is "unavailable", so the form is filled by hand. */
    static final class NoMedicineReference implements MedicineReference {

        @Override
        public SearchResult search(String query, int limit) {
            throw new MedicineLookupException(Failure.UNAVAILABLE, "No medicine data provider configured");
        }

        @Override
        public Product product(String productId) {
            throw new MedicineLookupException(Failure.UNAVAILABLE, "No medicine data provider configured");
        }

        @Override
        public String source() {
            return "none";
        }
    }
}

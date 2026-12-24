package com.setupsworks.marunthagam.modules.integrations.openfda;

import java.time.Clock;
import java.util.List;

import com.setupsworks.marunthagam.modules.integrations.api.DrugLabelReference;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

/** Picks the drug label adapter from configuration (meno.integrations.openfda.provider). */
@Configuration(proxyBeanMethods = false)
class DrugLabelReferenceConfig {

    @Bean
    DrugLabelReference drugLabelReference(OpenFdaProperties properties, Clock clock) {
        return switch (properties.provider()) {
            case "openfda" -> new OpenFdaAdapter(properties, clock, RestClient.builder());
            case "none" -> new NoDrugLabelReference();
            default -> throw new IllegalStateException("Unknown MENO_OPENFDA_PROVIDER: " + properties.provider()
                    + " (use none or openfda)");
        };
    }

    /** No provider chosen: every lookup is "unavailable" and the label panel stays hidden. */
    static final class NoDrugLabelReference implements DrugLabelReference {

        @Override
        public List<Label> search(String name, int limit) {
            throw new LabelLookupException(Failure.UNAVAILABLE, "No drug label provider configured");
        }

        @Override
        public Label label(String setId) {
            throw new LabelLookupException(Failure.UNAVAILABLE, "No drug label provider configured");
        }

        @Override
        public String source() {
            return "none";
        }
    }
}

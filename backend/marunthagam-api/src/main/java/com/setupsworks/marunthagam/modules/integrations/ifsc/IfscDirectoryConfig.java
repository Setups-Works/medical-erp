package com.setupsworks.marunthagam.modules.integrations.ifsc;

import java.util.Optional;

import com.setupsworks.marunthagam.modules.integrations.api.IfscDirectory;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Picks the online IFSC directory from configuration (meno.integrations.ifsc.provider). */
@Configuration(proxyBeanMethods = false)
class IfscDirectoryConfig {

    @Bean
    IfscDirectory ifscDirectory(IfscProviderProperties properties) {
        return switch (properties.provider()) {
            case "razorpay" -> new RazorpayIfscAdapter(properties);
            case "none" -> new NoIfscDirectory();
            default -> throw new IllegalStateException("Unknown MENO_IFSC_PROVIDER: " + properties.provider()
                    + " (use razorpay or none)");
        };
    }

    /** Online lookup switched off: every IFSC outside Marunthagam's own list is unknown, so the user types the details. */
    static final class NoIfscDirectory implements IfscDirectory {

        @Override
        public Optional<BankBranch> branch(String ifsc) {
            return Optional.empty();
        }

        @Override
        public String source() {
            return "none";
        }
    }
}

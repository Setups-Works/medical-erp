package com.setupsworks.marunthagam.modules.tenancy.service;

import java.util.Objects;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.setupsworks.marunthagam.modules.notification.api.OutboundPolicy;

/** ADM-20: the business's email footer. Depends only on the database, so the senders can use it. */
@Component
class BrandingFooterPolicy implements OutboundPolicy {

    private final JdbcTemplate jdbc;

    BrandingFooterPolicy(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public String emailFooter(UUID tenantId) {
        return jdbc.queryForList("select email_footer from tenant_branding where tenant_id = ?", String.class, tenantId)
                .stream().filter(Objects::nonNull).findFirst().orElse("");
    }
}

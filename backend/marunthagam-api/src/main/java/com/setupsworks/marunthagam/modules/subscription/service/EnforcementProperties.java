package com.setupsworks.marunthagam.modules.subscription.service;

import java.util.List;
import java.util.Map;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * LIC-05 / LIC-06. Off until the business rule is confirmed (rule 9: a confidence C rule ships off). When on, new
 * records under {@code blockedPaths} are refused after the grace days, and {@code wholesalePaths} need a wholesale plan.
 */
@ConfigurationProperties("meno.subscription.enforcement")
public record EnforcementProperties(
        @DefaultValue("false") boolean enabled,
        @DefaultValue({ "/api/v1/pos", "/api/v1/sales/invoices", "/api/v1/sales/quotations", "/api/v1/sales-orders",
                "/api/v1/delivery-challans", "/api/v1/wholesale/invoices", "/api/v1/purchase-orders",
                "/api/v1/purchase-invoices", "/api/v1/goods-receipts", "/api/v1/stock-transfers",
                "/api/v1/admin/users", "/api/v1/team/invitations", "/api/v1/branches",
                "/api/v1/sync/devices" }) List<String> blockedPaths,
        @DefaultValue({ "/api/v1/pos/offline-bills", "/api/v1/pos/quote" }) List<String> allowedPaths,
        @DefaultValue({ "/api/v1/wholesale/invoices" }) List<String> wholesalePaths,
        @DefaultValue Map<String, List<String>> featurePaths) {
}

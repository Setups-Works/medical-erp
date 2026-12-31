package com.setupsworks.marunthagam.modules.party.api;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.money.CreditRules.Source;

/**
 * Read-only feed for the credit limit page (PTY-07, in reporting): the customers it lists with their credit terms, the
 * live overrides of a set of customers and the configured bounds. The caller checks permission.
 */
public interface CreditCustomers {

    /**
     * {@code type} is CUSTOMER or RETAILER; null limit / days = not set. {@code version} guards the next change.
     * {@code openingBalance} / {@code openingSide} (DR = they owe us, CR = we owe them) are null when none is recorded.
     * {@code creditLimit} / {@code creditDays} are the EFFECTIVE values (PTY-12: the customer's own, else their customer
     * group's, null = none); {@code ownCreditLimit} / {@code ownCreditDays} are the customer's own (what a change edits),
     * the sources say where each effective value comes from and {@code groupName} is the customer's group, if any.
     */
    record Customer(UUID id, String code, String name, String type, BigDecimal creditLimit, Integer creditDays,
            long version, BigDecimal openingBalance, String openingSide, BigDecimal ownCreditLimit,
            Integer ownCreditDays, Source limitSource, Source daysSource, String groupName, Integer maxOpenBills, Integer maxBillAgeDays) {
    }

    record LiveOverride(UUID id, BigDecimal amount, Instant validUntil, String reason, Instant grantedAt) {
    }

    /** Bounds that are configuration, not code: the largest limit, the longest credit days and override window. */
    record Limits(BigDecimal maxLimit, int maxDays, int overrideMaxHours) {
    }

    /**
     * Active customers and retailers (not merged into another) whose name, code or phone contains {@code search}
     * (case ignored, null = all), by name.
     */
    List<Customer> search(UUID tenantId, String search);

    /** One customer or retailer of the business, merged or not. */
    java.util.Optional<Customer> find(UUID tenantId, UUID customerId);

    /** The live override (active and not past its time) of each given customer; customers without one have no entry. */
    Map<UUID, LiveOverride> activeOverrides(UUID tenantId, Collection<UUID> customerIds);

    Limits limits();
}

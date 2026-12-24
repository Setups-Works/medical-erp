package com.setupsworks.marunthagam.modules.catalog.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * What the catalog needs to know about GST (CAT-02): which rate an HSN code carries on a day, and the business's own
 * rate rows. The taxation module owns those tables and implements this (it already depends on {@code catalog::api}, so
 * the dependency points this way round to keep the two modules free of a cycle). Current tenant only.
 */
public interface TaxRateDirectory {

    /** The mapping of this HSN valid on {@code on}, with its rate; empty when the HSN has none that day. */
    Optional<Rate> forHsn(String hsn, LocalDate on);

    /** Every HSN mapped on {@code on}, in code order, with its rate. */
    List<HsnRate> mapped(LocalDate on);

    record HsnRate(String hsn, Rate rate) {
    }

    /** One of the tenant's rate rows (any period); empty for an unknown id or another tenant's. */
    Optional<Rate> rate(UUID taxRateId);

    /** The rate rows valid on {@code on}, lowest rate first. */
    List<Rate> inForce(LocalDate on);

    /** {@code rate} and {@code cess} are percentages with two decimals. */
    record Rate(UUID id, BigDecimal rate, BigDecimal cess, LocalDate validFrom, LocalDate validTo) {
    }
}

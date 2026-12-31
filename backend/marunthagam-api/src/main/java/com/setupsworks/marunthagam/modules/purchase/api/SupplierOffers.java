package com.setupsworks.marunthagam.modules.purchase.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * What suppliers who are not on Marunthagam offer today (PUR-18): the price list they sent, and the rate contract agreed with
 * them (PTY-14) where that is cheaper or where they sent no list. Active suppliers and lists still valid only. The caller
 * checks permission.
 */
public interface SupplierOffers {

    /**
     * {@code id} null: a rate contract without a list, so nothing is known about stock. {@code itemId} null: not matched
     * to one of our medicines yet. {@code contract}: the rate is the agreed one. {@code stockQty} null: not known.
     */
    record Offer(UUID id, UUID supplierId, String supplierName, UUID itemId, String code, String name, String packLabel,
            String manufacturer, BigDecimal rate, BigDecimal discountPct, boolean contract, BigDecimal schemeBuy,
            BigDecimal schemeFree, BigDecimal stockQty, LocalDate asOf) {
    }

    /** Offers whose name or code matches the text, and every offer of the given medicines. */
    List<Offer> search(UUID tenantId, String text, Collection<UUID> itemIds, int limit);

    /** List offers by id; one that was replaced or has expired is left out. */
    List<Offer> find(UUID tenantId, Collection<UUID> offerIds);

    /** Contract rates of these medicines from suppliers without a valid list line for them. */
    List<Offer> contracts(UUID tenantId, Collection<UUID> itemIds);
}

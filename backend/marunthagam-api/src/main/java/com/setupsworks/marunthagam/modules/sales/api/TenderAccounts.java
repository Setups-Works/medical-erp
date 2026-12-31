package com.setupsworks.marunthagam.modules.sales.api;

import java.util.UUID;

/** Whether an invoice paid this way is left on the customer's account (implemented by {@code accounting}). */
public interface TenderAccounts {

    boolean onAccount(UUID tenantId, UUID partyId, String paymentMode);
}

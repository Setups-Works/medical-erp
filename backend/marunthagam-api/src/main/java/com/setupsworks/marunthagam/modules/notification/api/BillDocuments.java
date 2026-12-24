package com.setupsworks.marunthagam.modules.notification.api;

import java.util.Optional;
import java.util.UUID;

/**
 * The PDF of a posted sales bill, to attach to a message about it. Implemented by {@code sales}. No permission check:
 * the module that sends checks its own.
 */
public interface BillDocuments {

    /** Empty when the business in context has no posted bill with this id, or the PDF could not be made. */
    Optional<WhatsAppSender.Document> salesBill(UUID invoiceId);
}

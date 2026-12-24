package com.setupsworks.marunthagam.modules.sales.api;

import java.util.Optional;
import java.util.UUID;

/**
 * Read-only check that an invoice exists, for modules that link a document to a sale (a prescription links to the
 * invoice it supported). No permission check here; the caller's module does that.
 */
public interface SalesInvoiceLookup {

    /** The invoice header facts a link needs; {@code docNo} is the human number snapshot. */
    record InvoiceRef(UUID id, UUID branchId, String docNo, String status) {
    }

    /** The invoice when it belongs to the tenant, else empty (another tenant's id looks like a missing one). */
    Optional<InvoiceRef> find(UUID tenantId, UUID invoiceId);
}

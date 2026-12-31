package com.setupsworks.marunthagam.modules.sales.api;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Read-only view of the tenant's payment-mode master (Document masters, {@code payment_mode}) for modules that record
 * a payment (supplier payments). The list is the tenant's own and is never hard-coded by the caller. No permission
 * check here; the caller's module does that.
 */
public interface PaymentModeLookup {

    record ModeRef(String code, String name) {
    }

    /** The tenant's ACTIVE modes, by name. */
    List<ModeRef> activeModes(UUID tenantId);

    /** The ACTIVE mode with this code; empty when unknown, inactive or another tenant's. */
    Optional<ModeRef> activeMode(UUID tenantId, String code);

    /** The system code of the cash or bank ledger a mode settles to, active or not; empty for an unknown mode. */
    Optional<String> ledgerCode(UUID tenantId, String code);
}

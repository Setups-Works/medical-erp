package com.setupsworks.marunthagam.modules.accounting.service;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.accounting.repository.VoucherStore;
import com.setupsworks.marunthagam.modules.accounting.repository.VoucherStore.Entry;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.payment.api.ChequeBounced;
import com.setupsworks.marunthagam.security.TenantContext;

import java.time.Clock;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

/**
 * The bank charge of a bounced cheque billed to the customer (ACC-14), in the bounce transaction: Dr the customer's ledger,
 * Cr the Bank &amp; Card Charges ledger (the charge the bank took from us is recovered from them). GST on it is not worked out
 * (rule awaiting a CA, RESEARCHED_ANSWERS.md); the posting is off unless the business turned the setting on. One voucher per bounce.
 */
@Service
class ChequeBounceVoucherPoster {

    static final String SOURCE = "CHEQUE_BOUNCE";
    static final String CHARGE = "BOUNCE_CHARGE";
    private static final String RECOVERED_IN = "BANK_CHARGES";

    private final VoucherStore store;
    private final AuditRecorder audit;
    private final Clock clock;

    ChequeBounceVoucherPoster(VoucherStore store, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.audit = audit;
        this.clock = clock;
    }

    @EventListener
    void onBounced(ChequeBounced e) {
        if (store.exists(e.tenantId(), SOURCE, e.bounceId(), CHARGE)) {
            return;
        }
        UUID userId = TenantContext.userId().orElse(null);
        var now = clock.instant();
        String id = e.customerId().toString().replace("-", "");
        String name = e.customerName().length() > 120 ? e.customerName().substring(0, 120) : e.customerName();
        UUID party = store.partyLedger(e.tenantId(), e.customerId(), "CUS-" + id.substring(20), name, "ASSET", userId, now);
        UUID charges = store.systemLedger(e.tenantId(), RECOVERED_IN, userId, now);
        String narration = "Bank charge of the bounced cheque of receipt " + e.receiptDocNo();
        UUID voucher = store.insert(e.tenantId(), e.branchId(), CHARGE, e.on(), SOURCE, e.bounceId(), narration,
                List.of(new Entry(party, "DR", e.charge()), new Entry(charges, "CR", e.charge())), userId, now);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.VOUCHER, voucher, narration).after(Map.of("type", CHARGE, "lines", 2)));
    }
}

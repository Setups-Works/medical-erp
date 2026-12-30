package com.setupsworks.marunthagam.modules.accounting.service;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.accounting.repository.VoucherStore;
import com.setupsworks.marunthagam.modules.accounting.repository.VoucherStore.Entry;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.payment.api.OnlineRefundMoved;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

/**
 * POS-08: a credit note settled by refund is posted as paid from cash. When the money goes back through Razorpay instead, this
 * puts the cash back and takes it from the ledger the UPI payment came into. A refund that fails later is mirrored.
 */
@Service
class OnlineRefundVoucherPoster {

    static final String SOURCE = "ONLINE_REFUND";
    private static final String REVERSAL = SOURCE + "_REVERSAL";

    private final VoucherStore store;
    private final PostingRuleService rules;
    private final AuditRecorder audit;
    private final Clock clock;

    OnlineRefundVoucherPoster(VoucherStore store, PostingRuleService rules, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.rules = rules;
        this.audit = audit;
        this.clock = clock;
    }

    @EventListener
    void onMoved(OnlineRefundMoved e) {
        String type = e.failed() ? REVERSAL : SOURCE;
        if (store.exists(e.tenantId(), SOURCE, e.refundId(), type)) {
            return;
        }
        UUID userId = TenantContext.userId().orElse(null);
        var now = clock.instant();
        List<Entry> entries;
        if (e.failed()) {
            var sent = store.find(e.tenantId(), SOURCE, e.refundId(), SOURCE);
            if (sent.isEmpty()) {
                return;
            }
            entries = store.entries(e.tenantId(), sent.get().id()).stream()
                    .map(x -> new Entry(x.ledgerId(), "DR".equals(x.side()) ? "CR" : "DR", x.amount())).toList();
        } else {
            String upi = store.modeLedger(e.tenantId(), "UPI");
            UUID cash = store.systemLedger(e.tenantId(), rules.code(e.tenantId(), "SALE", "CASH", e.on()), userId, now);
            UUID online = store.systemLedger(e.tenantId(),
                    upi == null ? rules.code(e.tenantId(), "SALE", "CLEARING", e.on()) : upi, userId, now);
            entries = List.of(new Entry(cash, "DR", e.amount()), new Entry(online, "CR", e.amount()));
        }
        String narration = (e.failed() ? "Failed online refund of credit note " : "Online refund of credit note ") + e.creditNoteNo();
        UUID voucher = store.insert(e.tenantId(), e.branchId(), type, e.on(), SOURCE, e.refundId(), narration, entries, userId, now);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.VOUCHER, voucher, narration).after(Map.of("type", type, "lines", 2)));
    }
}

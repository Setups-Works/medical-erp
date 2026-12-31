package com.setupsworks.marunthagam.modules.accounting.service;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.accounting.service.VoucherBook.Entry;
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

    private final VoucherBook vouchers;
    private final PostingRuleService rules;
    private final AuditRecorder audit;
    private final Clock clock;

    OnlineRefundVoucherPoster(VoucherBook vouchers, PostingRuleService rules, AuditRecorder audit, Clock clock) {
        this.vouchers = vouchers;
        this.rules = rules;
        this.audit = audit;
        this.clock = clock;
    }

    @EventListener
    void onMoved(OnlineRefundMoved e) {
        String type = e.failed() ? REVERSAL : SOURCE;
        if (vouchers.exists(e.tenantId(), SOURCE, e.refundId(), type)) {
            return;
        }
        UUID userId = TenantContext.userId().orElse(null);
        var now = clock.instant();
        List<Entry> entries;
        if (e.failed()) {
            var sent = vouchers.mirror(e.tenantId(), SOURCE, e.refundId(), SOURCE);
            if (sent.isEmpty()) {
                return;
            }
            entries = sent.get();
        } else {
            String upi = vouchers.modeLedger(e.tenantId(), "UPI");
            UUID cash = vouchers.systemLedger(e.tenantId(), rules.code(e.tenantId(), "SALE", "CASH", e.on()), userId, now);
            UUID online = vouchers.systemLedger(e.tenantId(),
                    upi == null ? rules.code(e.tenantId(), "SALE", "CLEARING", e.on()) : upi, userId, now);
            entries = List.of(new Entry(cash, "DR", e.amount()), new Entry(online, "CR", e.amount()));
        }
        String narration = (e.failed() ? "Failed online refund of credit note " : "Online refund of credit note ") + e.creditNoteNo();
        UUID voucher = vouchers.insert(e.tenantId(), e.branchId(), type, e.on(), SOURCE, e.refundId(), narration, entries, userId, now);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.VOUCHER, voucher, narration).after(Map.of("type", type, "lines", 2)));
    }
}

package com.setupsworks.marunthagam.modules.accounting.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import com.setupsworks.marunthagam.modules.accounting.repository.VoucherStore;
import com.setupsworks.marunthagam.modules.accounting.repository.VoucherStore.Entry;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.taxation.api.RcmPosted;
import com.setupsworks.marunthagam.security.TenantContext;

/**
 * Books the reverse-charge liability (GST-12): Dr Input tax, Cr Output tax. A cancellation is the mirror. The expense
 * itself is booked where it is paid; this voucher is only the tax.
 */
@Component
class RcmVoucherPoster {

    private final VoucherStore store;
    private final PostingRuleService rules;
    private final AuditRecorder audit;
    private final Clock clock;

    RcmVoucherPoster(VoucherStore store, PostingRuleService rules, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.rules = rules;
        this.audit = audit;
        this.clock = clock;
    }

    @EventListener
    void onRcm(RcmPosted e) {
        String type = e.cancelled() ? "RCM_REVERSAL" : "RCM";
        if (store.exists(e.tenantId(), "RCM_SUPPLY", e.supplyId(), type)) {
            return;
        }
        UUID userId = TenantContext.userId().orElse(null);
        var now = clock.instant();
        List<Entry> entries = new ArrayList<>();
        Map<String, BigDecimal> heads = Map.of("CGST", e.cgst(), "SGST", e.sgst(), "IGST", e.igst());
        for (String head : List.of("CGST", "SGST", "IGST")) {
            BigDecimal amount = heads.get(head);
            if (amount.signum() <= 0) {
                continue;
            }
            UUID input = store.systemLedger(e.tenantId(),
                    rules.code(e.tenantId(), "PURCHASE", e.inputCredit() ? "INPUT_" + head : "PURCHASE", e.docDate()),
                    userId, now);
            UUID output = store.systemLedger(e.tenantId(),
                    rules.code(e.tenantId(), "SALE", "OUTPUT_" + head, e.docDate()), userId, now);
            entries.add(new Entry(input, e.cancelled() ? "CR" : "DR", amount));
            entries.add(new Entry(output, e.cancelled() ? "DR" : "CR", amount));
        }
        if (entries.isEmpty()) {
            return;
        }
        String narration = (e.cancelled() ? "Cancelled reverse charge " : "Reverse charge ") + e.docNo();
        UUID id = store.insert(e.tenantId(), e.branchId(), type, e.docDate(), "RCM_SUPPLY", e.supplyId(), narration,
                entries, userId, now);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.VOUCHER, id, narration));
    }
}

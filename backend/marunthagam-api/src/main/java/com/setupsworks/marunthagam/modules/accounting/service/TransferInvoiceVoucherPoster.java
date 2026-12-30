package com.setupsworks.marunthagam.modules.accounting.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.accounting.repository.VoucherStore;
import com.setupsworks.marunthagam.modules.accounting.repository.VoucherStore.Entry;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.taxation.api.TransferInvoicePosted;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * The books of a transfer between two GSTINs, one voucher at each branch in the invoice's own transaction. Sender: debit
 * the inter-branch account, credit goods sent and output GST. Receiver: debit goods received and input GST, credit the
 * inter-branch account. Cancelling the invoice posts both the other way round.
 */
@Component
class TransferInvoiceVoucherPoster {

    private static final String EVENT = "BRANCH_TRANSFER";
    private static final String SOURCE = "TRANSFER_INVOICE";

    private final VoucherStore store;
    private final PostingRuleService rules;
    private final AuditRecorder audit;
    private final Clock clock;

    TransferInvoiceVoucherPoster(VoucherStore store, PostingRuleService rules, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.rules = rules;
        this.audit = audit;
        this.clock = clock;
    }

    @EventListener
    void onInvoice(TransferInvoicePosted e) {
        BigDecimal total = e.taxable().add(e.cgst()).add(e.sgst()).add(e.igst());
        List<Entry> out = new ArrayList<>();
        entry(e, out, EVENT, "INTER_BRANCH", "DR", total);
        entry(e, out, EVENT, "OUTWARD", "CR", e.taxable());
        entry(e, out, "SALE", "OUTPUT_CGST", "CR", e.cgst());
        entry(e, out, "SALE", "OUTPUT_SGST", "CR", e.sgst());
        entry(e, out, "SALE", "OUTPUT_IGST", "CR", e.igst());
        post(e, e.fromBranchId(), "TRANSFER_OUT", out);
        List<Entry> in = new ArrayList<>();
        entry(e, in, EVENT, "INWARD", "DR", e.taxable());
        entry(e, in, "PURCHASE", "INPUT_CGST", "DR", e.cgst());
        entry(e, in, "PURCHASE", "INPUT_SGST", "DR", e.sgst());
        entry(e, in, "PURCHASE", "INPUT_IGST", "DR", e.igst());
        entry(e, in, EVENT, "INTER_BRANCH", "CR", total);
        post(e, e.toBranchId(), "TRANSFER_IN", in);
    }

    private void entry(TransferInvoicePosted e, List<Entry> to, String event, String role, String side, BigDecimal amount) {
        if (amount.signum() <= 0) {
            return;
        }
        UUID ledger = store.systemLedger(e.tenantId(), rules.code(e.tenantId(), event, role, e.docDate()), TenantContext.userId().orElse(null), clock.instant());
        to.add(new Entry(ledger, e.cancelled() ? ("DR".equals(side) ? "CR" : "DR") : side, amount));
    }

    private void post(TransferInvoicePosted e, UUID branchId, String type, List<Entry> entries) {
        String voucherType = e.cancelled() ? type + "_REVERSAL" : type;
        if (store.exists(e.tenantId(), SOURCE, e.invoiceId(), voucherType)) {
            return;
        }
        Instant now = clock.instant();
        String narration = (e.cancelled() ? "Cancelled transfer tax invoice " : "Transfer tax invoice ") + e.docNo();
        UUID id = store.insert(e.tenantId(), branchId, voucherType, e.docDate(), SOURCE, e.invoiceId(), narration, entries, TenantContext.userId().orElse(null), now);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.VOUCHER, id, narration));
    }
}

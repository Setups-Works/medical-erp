package com.setupsworks.marunthagam.modules.accounting.service;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.accounting.repository.VoucherStore;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.sales.api.GiftVoucherPosted;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Gift vouchers in the books (CRM-09). Sold: Dr cash or card / UPI clearing, Cr vouchers outstanding (a liability, no GST). Refunded: the opposite.
 * Expired and closed: Dr outstanding, Cr expired vouchers (income). A voucher that pays a bill is debited by {@link SalesVoucherPoster}.
 */
@Service
class GiftVoucherPoster {

    private static final String SOURCE = "GIFT_VOUCHER";

    private final VoucherStore vouchers;
    private final PostingRuleService rules;
    private final AuditRecorder audit;
    private final Clock clock;

    GiftVoucherPoster(VoucherStore vouchers, PostingRuleService rules, AuditRecorder audit, Clock clock) {
        this.vouchers = vouchers;
        this.rules = rules;
        this.audit = audit;
        this.clock = clock;
    }

    @EventListener
    @Transactional
    public void on(GiftVoucherPosted e) {
        String type = switch (e.kind()) {
            case "SALE" -> "RECEIPT";
            case "REFUND" -> "PAYMENT";
            default -> "JOURNAL";
        };
        if (vouchers.exists(e.tenantId(), SOURCE, e.entryId(), type)) {
            return;
        }
        UUID outstanding = ledger(e, "OUTSTANDING");
        UUID other = ledger(e, e.tender() == null ? "EXPIRED" : "CASH".equals(e.tender()) ? "CASH" : "CLEARING");
        boolean sold = "SALE".equals(e.kind());
        vouchers.insert(e.tenantId(), e.branchId(), type, e.on(), SOURCE, e.entryId(), e.label(),
                List.of(new VoucherStore.Entry(sold ? other : outstanding, "DR", e.amount()), new VoucherStore.Entry(sold ? outstanding : other, "CR", e.amount())),
                TenantContext.userId().orElse(null), clock.instant());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.VOUCHER, e.entryId(), "Posted to the books: " + e.label()));
    }

    private UUID ledger(GiftVoucherPosted e, String role) {
        return vouchers.systemLedger(e.tenantId(), rules.code(e.tenantId(), SOURCE, role, e.on()), TenantContext.userId().orElse(null), clock.instant());
    }
}

package com.setupsworks.marunthagam.modules.accounting.service;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.accounting.repository.VoucherRepository.Unbalanced;
import com.setupsworks.marunthagam.modules.accounting.repository.VoucherRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.DataHealthCheck;

import org.springframework.stereotype.Component;

/** Unbalanced vouchers (ADM-14). Read only. */
@Component
class VoucherBalanceHealthCheck implements DataHealthCheck {

    private final VoucherRepository vouchers;

    VoucherBalanceHealthCheck(VoucherRepository vouchers) {
        this.vouchers = vouchers;
    }

    @Override
    public String code() {
        return "UNBALANCED_VOUCHER";
    }

    @Override
    public String title() {
        return "Unbalanced vouchers";
    }

    @Override
    public int order() {
        return 20;
    }

    @Override
    public Found run(UUID tenantId, int limit) {
        List<Unbalanced> rows = vouchers.findUnbalanced(tenantId, limit);
        return new Found(rows.isEmpty() ? 0 : rows.getFirst().getFound(), rows.stream()
                .map(v -> new Finding(v.getType() + " · " + v.getDate(), "Debit " + v.getDebit().toPlainString()
                        + ", credit " + v.getCredit().toPlainString(), "/finance/day-book/")).toList());
    }
}

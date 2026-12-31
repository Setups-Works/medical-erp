package com.setupsworks.marunthagam.modules.accounting.service;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.exit.ErasureTask;
import com.setupsworks.marunthagam.modules.accounting.repository.VoucherRepository;

import org.springframework.stereotype.Component;

/** Nothing is deleted here: vouchers and books of account are kept by law (PLT-37). */
@Component
class AccountingErasureTask implements ErasureTask {

    private final VoucherRepository vouchers;

    AccountingErasureTask(VoucherRepository vouchers) {
        this.vouchers = vouchers;
    }

    @Override
    public String code() {
        return "BOOKS_OF_ACCOUNT";
    }

    @Override
    public String label() {
        return "Vouchers and books of account";
    }

    @Override
    public boolean erases() {
        return false;
    }

    @Override
    public long erase(UUID tenantId) {
        return 0;
    }

    @Override
    public List<Retained> retained(UUID tenantId) {
        long kept = vouchers.countByTenantId(tenantId);
        return kept == 0 ? List.of() : List.of(new Retained("BOOKS_OF_ACCOUNT", "Vouchers and books of account", kept,
                vouchers.findLastDate(tenantId).orElse(null)));
    }
}

package com.setupsworks.marunthagam.modules.accounting.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.accounting.service.VoucherBook.Entry;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Component;

/** Posts what the finance registers record; the source type of each voucher is its own type. */
@Component
class RegisterPoster {

    /** The two system ledgers money can come from or go to. */
    static final List<String> MONEY = List.of("CASH", "BANK_DEFAULT");

    private static final int SCALE = 4;

    private final VoucherBook vouchers;
    private final Clock clock;

    RegisterPoster(VoucherBook vouchers, Clock clock) {
        this.vouchers = vouchers;
        this.clock = clock;
    }

    Entry debit(UUID tenantId, String ledgerCode, BigDecimal amount) {
        return entry(tenantId, ledgerCode, "DR", amount);
    }

    Entry credit(UUID tenantId, String ledgerCode, BigDecimal amount) {
        return entry(tenantId, ledgerCode, "CR", amount);
    }

    private Entry entry(UUID tenantId, String ledgerCode, String side, BigDecimal amount) {
        return new Entry(vouchers.systemLedger(tenantId, ledgerCode, TenantContext.userId().orElse(null),
                clock.instant()), side, amount);
    }

    void post(UUID tenantId, String type, LocalDate date, UUID sourceId, String narration, List<Entry> entries) {
        vouchers.insert(tenantId, null, type, date, type, sourceId, narration, entries,
                TenantContext.userId().orElse(null), clock.instant());
    }

    /** An amount or rate as the registers keep it. */
    static BigDecimal kept(BigDecimal v) {
        return v.setScale(SCALE, RoundingMode.HALF_UP);
    }

    static boolean isText(String text, int max) {
        return text != null && !text.isBlank() && text.trim().length() <= max;
    }

    static boolean isPositive(BigDecimal v) {
        return v != null && kept(v).signum() > 0;
    }

    /** Above 0 and at most 100. */
    static boolean isRate(BigDecimal v) {
        return isPositive(v) && v.compareTo(BigDecimal.valueOf(100)) <= 0;
    }
}

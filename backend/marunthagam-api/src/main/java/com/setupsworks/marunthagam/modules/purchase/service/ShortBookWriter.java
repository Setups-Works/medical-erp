package com.setupsworks.marunthagam.modules.purchase.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseItem;
import com.setupsworks.marunthagam.modules.purchase.domain.ShortBookEntry;
import com.setupsworks.marunthagam.modules.purchase.domain.ShortBookStatus;
import com.setupsworks.marunthagam.modules.purchase.repository.ShortBookEntryRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Puts a medicine in a branch's short book, once: used by the short book page and by customers' stock requests. */
@Service
class ShortBookWriter {

    private final ShortBookEntryRepository entries;
    private final Clock clock;

    ShortBookWriter(ShortBookEntryRepository entries, Clock clock) {
        this.entries = entries;
        this.clock = clock;
    }

    /** Empty when the medicine is already waiting there. */
    @Transactional(propagation = Propagation.MANDATORY)
    Optional<ShortBookEntry> add(UUID tenantId, UUID branchId, PurchaseItem item, BigDecimal qty, String note, UUID by) {
        entries.lock("short_book:" + tenantId + ":" + branchId + ":" + item.getId());
        if (entries.existsByTenantIdAndBranchIdAndItemIdAndStatus(tenantId, branchId, item.getId(), ShortBookStatus.OPEN)) {
            return Optional.empty();
        }
        return Optional.of(entries.saveAndFlush(
                new ShortBookEntry(tenantId, branchId, item, qty, note, by, clock.instant())));
    }
}

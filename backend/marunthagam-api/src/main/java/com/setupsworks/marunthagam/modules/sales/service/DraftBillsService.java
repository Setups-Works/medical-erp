package com.setupsworks.marunthagam.modules.sales.service;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.api.DraftBills;

import org.springframework.stereotype.Service;

@Service
class DraftBillsService implements DraftBills {

    private final HeldBillService held;

    DraftBillsService(HeldBillService held) {
        this.held = held;
    }

    @Override
    public UUID hold(UUID branchId, String label, String customerName, String notes, List<Line> lines, UUID key) {
        return held.hold(new HeldBillService.NewHeldBill(branchId, label, null, customerName, notes, lines.stream()
                .map(l -> new HeldBillService.NewLine(l.itemId(), null, l.qty().stripTrailingZeros().toPlainString(), null, null, null, null)).toList()), key)
                .bill().id();
    }

    @Override
    public void discard(UUID id) {
        var bill = held.get(id);
        if ("HELD".equals(bill.status())) {
            held.discard(id, "\"" + bill.version() + "\"");
        }
    }
}

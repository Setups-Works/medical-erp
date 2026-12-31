package com.setupsworks.marunthagam.modules.sales.service;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.api.DraftBills;
import com.setupsworks.marunthagam.modules.sales.dto.request.HeldBillHoldRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.HeldBillLineRequest;
import com.setupsworks.marunthagam.security.PermissionChecker;

import org.springframework.stereotype.Service;

@Service
class DraftBillsService implements DraftBills {

    private final HeldBillService held;
    private final PermissionChecker permissions;

    DraftBillsService(HeldBillService held, PermissionChecker permissions) {
        this.held = held;
        this.permissions = permissions;
    }

    @Override
    public UUID hold(UUID branchId, String label, String customerName, String notes, List<Line> lines, UUID key) {
        permissions.require(HeldBillService.MANAGE);
        return held.hold(new HeldBillHoldRequest(branchId, label, null, customerName, notes, lines.stream()
                .map(l -> new HeldBillLineRequest(l.itemId(), null, l.qty().stripTrailingZeros().toPlainString(), null, null, null, null)).toList()), key)
                .bill().id();
    }

    @Override
    public void discard(UUID id) {
        permissions.require(HeldBillService.VIEW);
        permissions.require(HeldBillService.MANAGE);
        var bill = held.get(id);
        if ("HELD".equals(bill.status())) {
            held.discard(id, bill.version());
        }
    }
}

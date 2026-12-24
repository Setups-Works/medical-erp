package com.setupsworks.marunthagam.modules.purchase.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.domain.OrderAllocation.Pending;
import com.setupsworks.marunthagam.modules.purchase.domain.OrderAllocation.Received;
import com.setupsworks.marunthagam.modules.purchase.domain.OrderAllocation.Share;

import org.junit.jupiter.api.Test;

class OrderAllocationTest {

    private final UUID itemA = UUID.randomUUID();
    private final UUID itemB = UUID.randomUUID();
    private final UUID old = UUID.randomUUID();
    private final UUID newer = UUID.randomUUID();
    private final UUID oldLine = UUID.randomUUID();
    private final UUID newerLine = UUID.randomUUID();

    private static BigDecimal qty(String v) {
        return new BigDecimal(v);
    }

    @Test
    void fillsTheOldestOrderFirstAcrossSeveralBatches() {
        List<Share> shares = OrderAllocation.allocate(
                List.of(new Received(1, itemA, qty("6")), new Received(2, itemA, qty("9"))),
                List.of(new Pending(old, oldLine, itemA, qty("10")), new Pending(newer, newerLine, itemA, qty("3"))));

        // 6 + 4 on the old line, then 3 on the newer one; the last 2 are over what was ordered.
        assertThat(shares).containsExactly(new Share(1, old, oldLine, qty("6")), new Share(2, old, oldLine, qty("4")),
                new Share(2, newer, newerLine, qty("3")));
    }

    @Test
    void leavesOtherMedicinesAndNothingReceivedUnallocated() {
        assertThat(OrderAllocation.allocate(
                List.of(new Received(1, itemB, qty("5")), new Received(2, itemA, qty("0"))),
                List.of(new Pending(old, oldLine, itemA, qty("10"))))).isEmpty();
    }
}

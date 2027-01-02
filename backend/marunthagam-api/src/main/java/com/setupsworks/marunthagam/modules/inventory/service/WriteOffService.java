package com.setupsworks.marunthagam.modules.inventory.service;

import java.time.ZoneId;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.inventory.api.WriteOffs;
import com.setupsworks.marunthagam.modules.inventory.repository.WriteOffQueries.Row;
import com.setupsworks.marunthagam.modules.inventory.repository.WriteOffQueries;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link WriteOffs}: approved stock adjustments that took stock out, one per adjustment with its lines. */
@Service
class WriteOffService implements WriteOffs {

    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");

    private final WriteOffQueries store;

    WriteOffService(WriteOffQueries store) {
        this.store = store;
    }

    @Override
    @Transactional(readOnly = true)
    public List<WriteOff> approved(UUID tenantId, Collection<String> reasons, Collection<UUID> branches, String like, int limit) {
        if (reasons.isEmpty() || branches.isEmpty()) {
            return List.of();
        }
        return group(store.approved(tenantId, reasons, branches, like, limit));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<WriteOff> find(UUID tenantId, UUID adjustmentId) {
        return group(store.find(tenantId, adjustmentId)).stream().findFirst();
    }

    private static List<WriteOff> group(List<Row> rows) {
        Map<UUID, List<Row>> by = rows.stream().collect(Collectors.groupingBy(Row::id, LinkedHashMap::new, Collectors.toList()));
        return by.values().stream().map(l -> {
            Row a = l.getFirst();
            return new WriteOff(a.id(), a.docNo(), a.branchId(), a.branchName(), a.reason(), a.reasonLabel(),
                    a.decidedAt() == null ? null : a.decidedAt().atZone(ZONE).toLocalDate(), l.stream().map(Row::line).toList());
        }).toList();
    }
}
